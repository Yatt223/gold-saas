package com.goldsaas.gold_saas.platform;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.identity.*;
import com.goldsaas.gold_saas.platform.PlatformDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PlatformService {
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final RefreshTokenService sessions;

    @Transactional
    public CompanyDto createCompany(AuthUser me, CompanyRequest r) {
        Company c = new Company();
        c.setLegalName(r.legalName().trim());
        c.setRegistrationNumber(r.registrationNumber());
        c = companies.saveAndFlush(c);
        audit.record(c.getId(), me.userId(), "COMPANY_CREATED", "COMPANY", c.getId(), Map.of());
        return CompanyDto.from(c);
    }

    @Transactional(readOnly = true)
    public List<CompanyDto> listCompanies() {
        return companies.findAll().stream().map(CompanyDto::from).toList();
    }

    @Transactional
    public CompanyDto setCompanyStatus(AuthUser me, UUID id, String status) {
        Company c = company(id);
        c.setStatus(status);
        c = companies.saveAndFlush(c);
        audit.record(c.getId(), me.userId(), "COMPANY_" + status, "COMPANY", c.getId(), Map.of("status", status));
        return CompanyDto.from(c);
    }

    @Transactional
    public PlatformBranchDto createBranch(AuthUser me, UUID companyId, BranchRequest r) {
        Company c = company(companyId);
        if (!"ACTIVE".equals(c.getStatus())) throw bad("Entreprise suspendue");
        if (!List.of(Locale.getISOCountries()).contains(r.countryCode())) throw bad("Code pays invalide");
        if (!ZoneId.getAvailableZoneIds().contains(r.timezone())) throw bad("Fuseau horaire invalide");
        try {
            Currency.getInstance(r.baseCurrency());
        } catch (IllegalArgumentException e) {
            throw bad("Code devise invalide");
        }

        Branch b = new Branch();
        b.setCompanyId(c.getId());
        b.setCode(r.code());
        b.setName(r.name().trim());
        b.setCountryCode(r.countryCode());
        b.setTimezone(r.timezone());
        b.setBaseCurrency(r.baseCurrency());
        b = branches.saveAndFlush(b);   // code déjà utilisé dans l'entreprise -> 409

        audit.record(c.getId(), me.userId(), "BRANCH_CREATED", "BRANCH", b.getId(),
                Map.of("country", b.getCountryCode(), "currency", b.getBaseCurrency()));
        return PlatformBranchDto.from(b);
    }

    @Transactional(readOnly = true)
    public List<PlatformBranchDto> listBranches(UUID companyId) {
        company(companyId);
        return branches.findByCompanyId(companyId).stream().map(PlatformBranchDto::from).toList();
    }

    @Transactional
    public UserDtos.CreatedUser createOwner(AuthUser me, UUID companyId, OwnerRequest r) {
        Company c = company(companyId);
        Role ownerRole = roles.findByCode("OWNER")
                .orElseThrow(() -> new IllegalStateException("Rôle OWNER absent"));
        String temp = PasswordGenerator.generate();

        User u = new User();
        u.setCompanyId(c.getId());
        u.setEmail(r.email().trim().toLowerCase());
        u.setFullName(r.fullName().trim());
        u.setPasswordHash(encoder.encode(temp));
        u.setMustChangePassword(true);
        u.getRoles().add(ownerRole);
        u = users.saveAndFlush(u);       // e-mail déjà utilisé -> 409

        audit.record(c.getId(), me.userId(), "OWNER_CREATED", "USER", u.getId(), Map.of());
        return new UserDtos.CreatedUser(u.getId(), u.getEmail(), temp);
    }

    private Company company(UUID id) {
        return companies.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    @Transactional
    public UserDtos.CreatedUser resetOwnerPassword(AuthUser me, UUID companyId, UUID userId) {
        Company c = company(companyId);
        User u = users.findById(userId)
                .filter(x -> c.getId().equals(x.getCompanyId())
                        && x.getRoles().stream().anyMatch(r -> "OWNER".equals(r.getCode())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        String temp = PasswordGenerator.generate();
        u.setPasswordHash(encoder.encode(temp));
        u.setMustChangePassword(true);
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        u = users.saveAndFlush(u);
        sessions.revokeAll(u.getId(), Instant.now());

        audit.record(c.getId(), me.userId(), "OWNER_PASSWORD_RESET", "USER", u.getId(), Map.of());
        return new UserDtos.CreatedUser(u.getId(), u.getEmail(), temp);
    }
}