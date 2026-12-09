package com.goldsaas.gold_saas;

import com.goldsaas.gold_saas.identity.*;
import com.goldsaas.gold_saas.tenant.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Component
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {
    private final PermissionRepository permissions;
    private final RoleRepository roles;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    private static final List<String> ALL = List.of(
            "BRANCH_VIEW", "CUSTOMER_VIEW", "CUSTOMER_CREATE", "CUSTOMER_UPDATE", "CUSTOMER_KYC_REVIEW",
            "BENEFICIARY_VIEW", "BENEFICIARY_CREATE", "DOCUMENT_VIEW", "DOCUMENT_UPLOAD",
            "TRANSFER_CREATE", "TRANSFER_APPROVE");
    private static final List<String> AGENT = ALL.stream()
            .filter(p -> !p.equals("CUSTOMER_KYC_REVIEW") && !p.equals("TRANSFER_APPROVE")).toList();

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (companies.count() > 0) return;

        Map<String, Permission> perms = new HashMap<>();
        for (String code : ALL) perms.put(code, permissions.save(new Permission(code)));
        Role owner = role("OWNER", ALL, perms);
        Role manager = role("MANAGER", ALL, perms);
        Role agent = role("AGENT", AGENT, perms);

        Company alpha = company("Alpha Gold SARL");
        Branch bamako = branch(alpha, "BKO", "Bamako", "ML", "XOF");
        Branch dakar = branch(alpha, "DKR", "Dakar", "SN", "XOF");
        user(alpha, "alpha-owner@test.com", "Owner Alpha", owner);                    // tout le tenant
        user(alpha, "alpha-manager@test.com", "Manager Bamako", manager, bamako);
        user(alpha, "alpha-agent-bamako@test.com", "Agent Bamako", agent, bamako);
        user(alpha, "alpha-agent-dakar@test.com", "Agent Dakar", agent, dakar);

        Company beta = company("Beta Gold LLC");
        branch(beta, "DXB", "Dubai", "AE", "AED");
        user(beta, "beta-owner@test.com", "Owner Beta", owner);
    }

    private Role role(String code, Collection<String> codes, Map<String, Permission> byCode) {
        Role r = new Role(code);
        codes.forEach(c -> r.getPermissions().add(byCode.get(c)));
        return roles.save(r);
    }

    private Company company(String name) {
        Company c = new Company();
        c.setLegalName(name);
        return companies.save(c);
    }

    private Branch branch(Company c, String code, String name, String country, String currency) {
        Branch b = new Branch();
        b.setCompanyId(c.getId());
        b.setCode(code);
        b.setName(name);
        b.setCountryCode(country);
        b.setTimezone("UTC");
        b.setBaseCurrency(currency);
        return branches.save(b);
    }

    private void user(Company c, String email, String name, Role role, Branch... accessible) {
        User u = new User();
        u.setCompanyId(c.getId());
        u.setEmail(email);
        u.setFullName(name);
        u.setPasswordHash(encoder.encode("Password123!"));
        u.getRoles().add(role);
        for (Branch b : accessible) u.getBranchIds().add(b.getId());
        users.save(u);
    }
}