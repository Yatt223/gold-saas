package com.goldsaas.gold_saas.identity;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Slf4j
@Component
@Profile("prod")
@Order(3)
public class ProdBootstrap implements ApplicationRunner {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public ProdBootstrap(UserRepository users, RoleRepository roles, PasswordEncoder encoder,
                         @Value("${app.bootstrap.developer-email:}") String email,
                         @Value("${app.bootstrap.developer-password:}") String password) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByRolesCode("DEVELOPER")) return;
        if (email.isBlank() || password.isBlank()) {
            log.warn("Aucun compte développeur et BOOTSTRAP_DEVELOPER_EMAIL / BOOTSTRAP_DEVELOPER_PASSWORD absents.");
            return;
        }
        PasswordPolicy.check(password, email);

        User u = new User();
        u.setEmail(email.trim().toLowerCase(Locale.ROOT));
        u.setFullName("Développeur");
        u.setPasswordHash(encoder.encode(password));
        u.setMustChangePassword(true);
        u.getRoles().add(roles.findByCode("DEVELOPER").orElseThrow());
        users.save(u);
        log.info("Compte développeur initial créé (changement de mot de passe obligatoire à la première connexion).");
    }
}