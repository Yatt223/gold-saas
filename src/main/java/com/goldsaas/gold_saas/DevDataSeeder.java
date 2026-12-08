package com.goldsaas.gold_saas;

import com.goldsaas.gold_saas.identity.*;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import com.goldsaas.gold_saas.tenant.Company;
import com.goldsaas.gold_saas.tenant.CompanyRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;


import com.goldsaas.gold_saas.identity.Permission;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
@Component
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {
    private final PermissionRepository permissions;
    private final RoleRepository roles;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (companies.count() > 0) return;

        Set<Permission> perms = new HashSet<>();
        for (String code : List.of("BRANCH_VIEW", "CUSTOMER_CREATE", "TRANSFER_CREATE", "TRANSFER_APPROVE")) {
            perms.add(permissions.save(new Permission(code)));
        }
        Role owner = new Role("OWNER");
        owner.setPermissions(perms);
        owner = roles.save(owner);

        createTenant("Alpha Gold SARL", "alpha-owner@test.com", "ML", "XOF", "Bamako", owner);
        createTenant("Beta Gold LLC", "beta-owner@test.com", "AE", "AED", "Dubai", owner);
    }

    private void createTenant(String name, String email, String country, String currency,
                              String branchName, Role role) {
        Company c = new Company();
        c.setLegalName(name);
        c = companies.save(c);

        Branch b = new Branch();
        b.setCompanyId(c.getId());
        b.setCode("HQ");
        b.setName(branchName);
        b.setCountryCode(country);
        b.setTimezone("UTC");
        b.setBaseCurrency(currency);
        branches.save(b);

        User u = new User();
        u.setCompanyId(c.getId());
        u.setEmail(email);
        u.setFullName("Owner " + name);
        u.setPasswordHash(encoder.encode("Password123!"));
        u.getRoles().add(role);
        users.save(u);
    }
}