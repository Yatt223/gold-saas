package com.goldsaas.gold_saas.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Catalogue de référence des droits et des rôles : source unique, utilisée en développement comme en production. */
public final class AccessCatalog {
    private AccessCatalog() {}

    public record RoleDefinition(int level, List<String> permissions) {}

    public static final List<String> PLATFORM = List.of(
            "PLATFORM_COMPANY_MANAGE", "PLATFORM_BRANCH_MANAGE", "PLATFORM_OWNER_CREATE");

    public static final List<String> BUSINESS = List.of(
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

    public static final List<String> MANAGER = BUSINESS.stream()
            .filter(p -> !p.equals("USER_MANAGE") && !p.equals("COMMISSION_MANAGE")
                    && !p.equals("MARKET_RATE_APPROVE") && !p.equals("TRANSFER_LIMIT_MANAGE")
                    && !p.equals("REPORT_COMPANY")).toList();

    public static final List<String> AGENT = MANAGER.stream()
            .filter(p -> !p.equals("CUSTOMER_KYC_REVIEW") && !p.equals("TRANSFER_APPROVE")
                    && !p.equals("TRANSFER_CANCEL") && !p.equals("TRANSFER_COMPLIANCE_HOLD")
                    && !p.equals("MARKET_RATE_CREATE") && !p.equals("GOLD_PURCHASE_CANCEL")
                    && !p.startsWith("CASH_") && !p.startsWith("STOCK_") && !p.startsWith("REPORT_")).toList();

    public static final Map<String, RoleDefinition> ROLES = Map.of(
            "DEVELOPER", new RoleDefinition(0, PLATFORM),
            "OWNER", new RoleDefinition(10, BUSINESS),
            "MANAGER", new RoleDefinition(20, MANAGER),
            "AGENT", new RoleDefinition(30, AGENT));

    public static List<String> allPermissions() {
        List<String> all = new ArrayList<>(PLATFORM);
        all.addAll(BUSINESS);
        return all;
    }
}