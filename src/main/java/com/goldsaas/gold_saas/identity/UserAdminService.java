package com.goldsaas.gold_saas.identity;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class UserAdminService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final BranchRepository branches;
    private final AccessService access;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final RefreshTokenService sessions;

    @Transactional
    public UserDtos.CreatedUser create(AuthUser me, UserDtos.CreateUserRequest r) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);

        Role role = roles.findByCode(r.role()).orElseThrow(() -> bad("Rôle inconnu"));
        if (role.getLevel() <= level(actor)) throw forbidden("Vous ne pouvez pas créer un utilisateur de ce niveau");

        Set<UUID> branchIds = nullSafe(r.branchIds());
        if (branchIds.isEmpty()) throw bad("Au moins un bureau est obligatoire");
        checkBranches(me, companyId, branchIds);

        Set<Permission> extras = resolve(r.extraPermissions());
        checkGrantable(actor, role.getPermissions(), extras);

        String temp = PasswordGenerator.generate();
        User u = new User();
        u.setCompanyId(companyId);
        u.setEmail(r.email().trim().toLowerCase());
        u.setFullName(r.fullName().trim());
        u.setPasswordHash(encoder.encode(temp));
        u.setMustChangePassword(true);
        u.getRoles().add(role);
        u.getBranchIds().addAll(branchIds);
        u.getExtraPermissions().addAll(extras);
        u = users.saveAndFlush(u);

        audit.record(companyId, me.userId(), "USER_CREATED", "USER", u.getId(),
                Map.of("role", role.getCode(), "branchCount", branchIds.size()));
        return new UserDtos.CreatedUser(u.getId(), u.getEmail(), temp);
    }

    @Transactional(readOnly = true)
    public List<UserDtos.UserDto> list(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);
        boolean companyWide = access.isCompanyWide(actor);
        Set<UUID> mine = access.accessibleBranchIds(me);
        return users.findByCompanyId(companyId).stream()
                .filter(u -> level(u) > level(actor))
                .filter(u -> companyWide || u.getBranchIds().stream().anyMatch(mine::contains))
                .map(UserDtos.UserDto::from).toList();
    }

    @Transactional
    public UserDtos.UserDto updateAccess(AuthUser me, UUID id, UserDtos.UpdateAccessRequest r) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);
        User target = loadManageable(me, actor, companyId, id);

        Set<UUID> requested = nullSafe(r.branchIds());
        if (requested.isEmpty() && !access.isCompanyWide(target)) throw bad("Au moins un bureau est obligatoire");
        checkBranches(me, companyId, requested);

        Set<Permission> extras = resolve(r.extraPermissions());
        Set<Permission> rolePerms = target.getRoles().stream()
                .flatMap(x -> x.getPermissions().stream()).collect(Collectors.toSet());
        checkGrantable(actor, rolePerms, extras);

        // on ne retire jamais un bureau que l'acteur ne gère pas lui-même
        Set<UUID> mine = access.accessibleBranchIds(me);
        Set<UUID> kept = target.getBranchIds().stream().filter(b -> !mine.contains(b)).collect(Collectors.toSet());
        target.getBranchIds().clear();
        target.getBranchIds().addAll(kept);
        target.getBranchIds().addAll(requested);
        target.getExtraPermissions().clear();
        target.getExtraPermissions().addAll(extras);
        target = users.saveAndFlush(target);

        audit.record(companyId, me.userId(), "USER_ACCESS_UPDATED", "USER", target.getId(),
                Map.of("branchCount", target.getBranchIds().size(), "extraPermissionCount", extras.size()));
        return UserDtos.UserDto.from(target);
    }

    @Transactional
    public UserDtos.UserDto setStatus(AuthUser me, UUID id, String status) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);
        User target = loadManageable(me, actor, companyId, id);
        target.setStatus(status);
        target = users.saveAndFlush(target);
        if ("DISABLED".equals(status)) sessions.revokeAll(target.getId(), Instant.now());   // déconnexion immédiate
        audit.record(companyId, me.userId(), "USER_" + status, "USER", target.getId(), Map.of("status", status));
        return UserDtos.UserDto.from(target);
    }

    // ---------- règles ----------

    private User loadManageable(AuthUser me, User actor, UUID companyId, UUID id) {
        User target = users.findById(id)
                .filter(t -> companyId.equals(t.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (target.getId().equals(actor.getId())) throw forbidden("Vous ne pouvez pas modifier votre propre accès");
        if (level(target) <= level(actor)) throw forbidden("Utilisateur de niveau supérieur ou égal");
        if (!access.isCompanyWide(actor)) {
            Set<UUID> mine = access.accessibleBranchIds(me);
            if (target.getBranchIds().stream().noneMatch(mine::contains)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
        }
        return target;
    }

    private void checkBranches(AuthUser me, UUID companyId, Set<UUID> ids) {
        Set<UUID> inCompany = branches.findByCompanyId(companyId).stream().map(Branch::getId).collect(Collectors.toSet());
        if (!inCompany.containsAll(ids)) throw bad("Bureau inconnu");
        if (!access.accessibleBranchIds(me).containsAll(ids)) throw forbidden("Bureau hors de votre périmètre");
    }

    /** Anti-élévation : on n'accorde que des droits qu'on possède soi-même. */
    private void checkGrantable(User actor, Collection<Permission> rolePerms, Collection<Permission> extras) {
        Set<String> have = actor.effectivePermissionCodes();
        boolean ok = Stream.concat(rolePerms.stream(), extras.stream()).allMatch(p -> have.contains(p.getCode()));
        if (!ok) throw forbidden("Vous ne pouvez pas accorder un droit que vous ne possédez pas");
    }

    private Set<Permission> resolve(Set<String> codes) {
        Set<Permission> out = new HashSet<>();
        for (String c : nullSafe(codes)) {
            out.add(permissions.findByCode(c).orElseThrow(() -> bad("Droit inconnu : " + c)));
        }
        return out;
    }

    private static int level(User u) {
        return u.getRoles().stream().mapToInt(Role::getLevel).min().orElse(Integer.MAX_VALUE);
    }

    private static <T> Set<T> nullSafe(Set<T> s) { return s == null ? Set.of() : s; }

    private ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private ResponseStatusException forbidden(String m) { return new ResponseStatusException(HttpStatus.FORBIDDEN, m); }

    /** Mot de passe temporaire affiché une seule fois ; toutes les sessions de l'utilisateur sont fermées. */
    @Transactional
    public UserDtos.CreatedUser resetPassword(AuthUser me, UUID id) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);
        User target = loadManageable(me, actor, companyId, id);      // mêmes règles de niveau et de bureaux

        String temp = PasswordGenerator.generate();
        target.setPasswordHash(encoder.encode(temp));
        target.setMustChangePassword(true);
        target.setFailedLoginAttempts(0);
        target.setLockedUntil(null);
        target = users.saveAndFlush(target);
        sessions.revokeAll(target.getId(), Instant.now());

        audit.record(companyId, me.userId(), "USER_PASSWORD_RESET", "USER", target.getId(), Map.of());
        return new UserDtos.CreatedUser(target.getId(), target.getEmail(), temp);
    }
}