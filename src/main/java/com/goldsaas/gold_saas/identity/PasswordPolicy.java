package com.goldsaas.gold_saas.identity;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Set;

public final class PasswordPolicy {
    private static final Set<String> COMMON = Set.of("password123!", "motdepasse123!", "azerty123456!",
            "qwerty123456!", "changeme1234!", "welcome12345!");

    private PasswordPolicy() {}

    public static void check(String candidate, String email) {
        if (candidate == null || candidate.length() < 12 || candidate.length() > 100) {
            throw bad("Le mot de passe doit contenir entre 12 et 100 caractères");
        }
        int classes = 0;
        if (candidate.chars().anyMatch(Character::isLowerCase)) classes++;
        if (candidate.chars().anyMatch(Character::isUpperCase)) classes++;
        if (candidate.chars().anyMatch(Character::isDigit)) classes++;
        if (candidate.chars().anyMatch(c -> !Character.isLetterOrDigit(c))) classes++;
        if (classes < 3) {
            throw bad("Mélangez au moins 3 types de caractères : minuscules, majuscules, chiffres, symboles");
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) throw bad("Mot de passe trop courant");

        String local = email == null ? "" : email.substring(0, Math.max(email.indexOf('@'), 0)).toLowerCase(Locale.ROOT);
        if (local.length() >= 4 && lower.contains(local)) {
            throw bad("Le mot de passe ne doit pas contenir votre identifiant");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}