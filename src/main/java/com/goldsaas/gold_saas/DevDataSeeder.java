package com.goldsaas.gold_saas;

import com.goldsaas.gold_saas.identity.*;
import com.goldsaas.gold_saas.tenant.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@Order(2)
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {
    private final RoleRepository roles;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (companies.count() > 0) return;

        Role developer = role("DEVELOPER");
        Role owner = role("OWNER");
        Role manager = role("MANAGER");
        Role agent = role("AGENT");

        user(null, "developer@test.com", "Développeur", developer);   // sans entreprise

        Company alpha = company("Alpha Gold SARL");
        Branch bamako = branch(alpha, "BKO", "Bamako", "ML", "XOF");
        Branch dakar = branch(alpha, "DKR", "Dakar", "SN", "XOF");
        Branch dubai = branch(alpha, "DXB", "Dubai", "AE", "AED");
        user(alpha, "alpha-owner@test.com", "Owner Alpha", owner);
        user(alpha, "alpha-manager@test.com", "Manager Bamako", manager, bamako);
        user(alpha, "alpha-agent-bamako@test.com", "Agent Bamako", agent, bamako);
        user(alpha, "alpha-agent-dakar@test.com", "Agent Dakar", agent, dakar);
        user(alpha, "alpha-agent-dubai@test.com", "Agent Dubai", agent, dubai);

        Company beta = company("Beta Gold LLC");
        branch(beta, "DXB", "Dubai", "AE", "AED");
        user(beta, "beta-owner@test.com", "Owner Beta", owner);
    }

    private Role role(String code) {
        return roles.findByCode(code).orElseThrow(() -> new IllegalStateException("Rôle absent : " + code));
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
        u.setCompanyId(c == null ? null : c.getId());
        u.setEmail(email);
        u.setFullName(name);
        u.setPasswordHash(encoder.encode("Password123!"));
        u.getRoles().add(role);
        for (Branch b : accessible) u.getBranchIds().add(b.getId());
        users.save(u);
    }
}