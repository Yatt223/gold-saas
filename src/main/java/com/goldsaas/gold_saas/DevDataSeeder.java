package com.goldsaas.gold_saas;

import com.goldsaas.gold_saas.identity.*;
import com.goldsaas.gold_saas.tenant.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {
    private final PermissionRepository permissions;
    private final RoleRepository roles;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    private static final List<String> PLATFORM = List.of(
            "PLATFORM_COMPANY_MANAGE", "PLATFORM_BRANCH_MANAGE", "PLATFORM_OWNER_CREATE");

    private static final List<String> BUSINESS = List.of(
            "BRANCH_VIEW", "CUSTOMER_VIEW", "CUSTOMER_CREATE", "CUSTOMER_UPDATE", "CUSTOMER_KYC_REVIEW",
            "BENEFICIARY_VIEW", "BENEFICIARY_CREATE", "DOCUMENT_VIEW", "DOCUMENT_UPLOAD",
            "TRANSFER_VIEW", "TRANSFER_CREATE", "TRANSFER_APPROVE", "TRANSFER_CANCEL", "TRANSFER_LIMIT_MANAGE",
            "TRANSFER_RECEIVE", "TRANSFER_PAYOUT", "TRANSFER_COMPLIANCE_HOLD",
            "USER_MANAGE",
            "MARKET_RATE_VIEW", "MARKET_RATE_CREATE", "MARKET_RATE_APPROVE",
            "COMMISSION_VIEW", "COMMISSION_MANAGE", "PRICING_SIMULATE",
            "GOLD_PURCHASE_VIEW", "GOLD_PURCHASE_CREATE", "GOLD_PURCHASE_ACCEPT",
            "GOLD_PURCHASE_SETTLE", "GOLD_PURCHASE_PAYOUT", "GOLD_PURCHASE_CANCEL",
            "CASH_VIEW", "CASH_MANAGE", "CASH_COUNT", "STOCK_VIEW", "STOCK_MANAGE",
            "REPORT_VIEW", "REPORT_COMPANY", "REPORT_EXPORT");

    // le responsable voit les rapports de ses bureaux ; les rapports de l'entreprise sont réservés au propriétaire
    private static final List<String> MANAGER = BUSINESS.stream()
            .filter(p -> !p.equals("USER_MANAGE") && !p.equals("COMMISSION_MANAGE")
                    && !p.equals("MARKET_RATE_APPROVE") && !p.equals("TRANSFER_LIMIT_MANAGE")
                    && !p.equals("REPORT_COMPANY")).toList();

    private static final List<String> AGENT = MANAGER.stream()
            .filter(p -> !p.equals("CUSTOMER_KYC_REVIEW") && !p.equals("TRANSFER_APPROVE")
                    && !p.equals("TRANSFER_CANCEL") && !p.equals("TRANSFER_COMPLIANCE_HOLD")
                    && !p.equals("MARKET_RATE_CREATE") && !p.equals("GOLD_PURCHASE_CANCEL")
                    && !p.startsWith("CASH_") && !p.startsWith("STOCK_") && !p.startsWith("REPORT_")).toList();
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (companies.count() > 0) return;

        Map<String, Permission> perms = new HashMap<>();
        for (String code : concat(PLATFORM, BUSINESS)) perms.put(code, permissions.save(new Permission(code)));

        Role developer = role("DEVELOPER", 0, PLATFORM, perms);
        Role owner = role("OWNER", 10, BUSINESS, perms);
        Role manager = role("MANAGER", 20, MANAGER, perms);
        Role agent = role("AGENT", 30, AGENT, perms);

        user(null, "developer@test.com", "Développeur", developer);   // sans entreprise

        Company alpha = company("Alpha Gold SARL");
        Branch bamako = branch(alpha, "BKO", "Bamako", "ML", "XOF");
        Branch dakar = branch(alpha, "DKR", "Dakar", "SN", "XOF");
        user(alpha, "alpha-owner@test.com", "Owner Alpha", owner);
        user(alpha, "alpha-manager@test.com", "Manager Bamako", manager, bamako);
        user(alpha, "alpha-agent-bamako@test.com", "Agent Bamako", agent, bamako);
        user(alpha, "alpha-agent-dakar@test.com", "Agent Dakar", agent, dakar);

        Company beta = company("Beta Gold LLC");
        branch(beta, "DXB", "Dubai", "AE", "AED");
        user(beta, "beta-owner@test.com", "Owner Beta", owner);
        Branch dubai = branch(alpha, "DXB", "Dubai", "AE", "AED");
        user(alpha, "alpha-agent-dubai@test.com", "Agent Dubai", agent, dubai);
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> l = new ArrayList<>(a);
        l.addAll(b);
        return l;
    }

    private Role role(String code, int level, Collection<String> codes, Map<String, Permission> byCode) {
        Role r = new Role(code, level);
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
        u.setCompanyId(c == null ? null : c.getId());
        u.setEmail(email);
        u.setFullName(name);
        u.setPasswordHash(encoder.encode("Password123!"));
        u.getRoles().add(role);
        for (Branch b : accessible) u.getBranchIds().add(b.getId());
        users.save(u);
    }
}