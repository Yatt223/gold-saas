package com.goldsaas.gold_saas.identity;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.security.JwtService;
import com.goldsaas.gold_saas.tenant.CompanyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {
    private static final String INVALID = "Identifiants invalides";

    private final UserRepository users;
    private final CompanyRepository companies;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RefreshTokenService sessions;
    private final AuditService audit;
    private final int maxFailedAttempts;
    private final long lockMinutes;
    private final String dummyHash;

    public AuthService(UserRepository users, CompanyRepository companies, PasswordEncoder encoder, JwtService jwt,
                       RefreshTokenService sessions, AuditService audit,
                       @Value("${app.auth.max-failed-attempts:5}") int maxFailedAttempts,
                       @Value("${app.auth.lock-minutes:15}") long lockMinutes) {
        this.users = users;
        this.companies = companies;
        this.encoder = encoder;
        this.jwt = jwt;
        this.sessions = sessions;
        this.audit = audit;
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockMinutes = lockMinutes;
        this.dummyHash = encoder.encode("mot-de-passe-factice-pour-egaliser-le-temps");
    }

    public record Session(String accessToken, boolean mustChangePassword, long expiresInSeconds,
                          String refreshToken, Instant refreshExpiresAt) {}

    /** noRollbackFor : le compteur d'échecs doit être conservé même quand la réponse est une erreur. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Session login(String rawEmail, String password, ClientInfo client) {
        Instant now = Instant.now();
        User user = users.findByEmail(rawEmail.trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash);       // même durée de traitement : pas d'énumération par le temps de réponse
            throw invalid();
        }
        clearExpiredLock(user, now);
        boolean locked = user.getLockedUntil() != null;
        boolean passwordOk = encoder.matches(password, user.getPasswordHash());

        if (!passwordOk && !locked && "ACTIVE".equals(user.getStatus())) registerFailure(user, now);
        if (locked || !passwordOk || !canLogin(user)) throw invalid();

        user.setFailedLoginAttempts(0);
        user.setLastLoginAt(now);
        users.save(user);

        RefreshTokenService.Issued issued = sessions.start(user.getId(), client, now);
        return session(user, issued.raw(), issued.expiresAt());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Session refresh(String rawRefresh, ClientInfo client) {
        Instant now = Instant.now();
        RefreshTokenService.Rotation r;
        try {
            r = sessions.rotate(rawRefresh, client, now);
        } catch (RefreshTokenService.ReuseDetected e) {
            users.findById(e.getUserId()).ifPresent(u -> auditUser(u, "REFRESH_TOKEN_REUSE", Map.of()));
            throw e;
        }
        User user = users.findById(r.userId()).filter(this::canLogin).orElse(null);
        if (user == null) {                              // compte désactivé ou entreprise suspendue entre-temps
            sessions.revokeFamily(r.familyId(), now);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session invalide");
        }
        return session(user, r.raw(), r.expiresAt());   // droits relus en base : toujours à jour
    }

    @Transactional
    public void logout(String rawRefresh) {
        sessions.revokeFamilyOf(rawRefresh, Instant.now());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Session changePassword(UUID userId, String current, String next, ClientInfo client) {
        Instant now = Instant.now();
        User user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        clearExpiredLock(user, now);
        boolean locked = user.getLockedUntil() != null;
        boolean currentOk = encoder.matches(current, user.getPasswordHash());
        if (locked || !currentOk) {
            if (!locked) registerFailure(user, now);    // un jeton volé ne permet pas de deviner le mot de passe
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Mot de passe actuel incorrect");
        }
        if (current.equals(next)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le nouveau mot de passe doit être différent");
        }
        PasswordPolicy.check(next, user.getEmail());

        user.setPasswordHash(encoder.encode(next));
        user.setMustChangePassword(false);
        user.setFailedLoginAttempts(0);
        users.saveAndFlush(user);

        sessions.revokeAll(user.getId(), now);          // toutes les autres sessions sont fermées
        auditUser(user, "PASSWORD_CHANGED", Map.of());
        RefreshTokenService.Issued issued = sessions.start(user.getId(), client, now);
        return session(user, issued.raw(), issued.expiresAt());
    }

    // ---------- interne ----------

    private void registerFailure(User user, Instant now) {
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        auditUser(user, "LOGIN_FAILED", Map.of("attempt", attempts));
        if (attempts >= maxFailedAttempts) {
            user.setLockedUntil(now.plus(Duration.ofMinutes(lockMinutes)));
            auditUser(user, "ACCOUNT_LOCKED", Map.of("minutes", lockMinutes));
        }
        users.save(user);
    }

    private void clearExpiredLock(User user, Instant now) {
        if (user.getLockedUntil() != null && !user.getLockedUntil().isAfter(now)) {
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
        }
    }

    private boolean canLogin(User u) {
        return "ACTIVE".equals(u.getStatus()) && companyActive(u);
    }

    private boolean companyActive(User u) {
        return u.getCompanyId() == null
                || companies.findById(u.getCompanyId()).map(c -> "ACTIVE".equals(c.getStatus())).orElse(false);
    }

    private Session session(User user, String refreshRaw, Instant refreshExpires) {
        return new Session(jwt.generate(user), user.isMustChangePassword(), jwt.expiresInSeconds(),
                refreshRaw, refreshExpires);
    }

    /** Le compte développeur n'a pas d'entreprise : pas d'événement d'audit rattaché. */
    private void auditUser(User u, String action, Map<String, Object> details) {
        if (u.getCompanyId() != null) audit.record(u.getCompanyId(), u.getId(), action, "USER", u.getId(), details);
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID);
    }
}