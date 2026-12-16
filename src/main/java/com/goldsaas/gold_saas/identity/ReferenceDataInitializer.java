package com.goldsaas.gold_saas.identity;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Component
@Order(1)
@RequiredArgsConstructor
public class ReferenceDataInitializer implements ApplicationRunner {
    private final PermissionRepository permissions;
    private final RoleRepository roles;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, Permission> byCode = new HashMap<>();
        for (String code : AccessCatalog.allPermissions()) {
            byCode.put(code, permissions.findByCode(code).orElseGet(() -> permissions.save(new Permission(code))));
        }
        AccessCatalog.ROLES.forEach((code, def) -> {
            Role role = roles.findByCode(code).orElseGet(() -> new Role(code, def.level()));
            def.permissions().forEach(p -> role.getPermissions().add(byCode.get(p)));
            roles.save(role);
        });
    }
}