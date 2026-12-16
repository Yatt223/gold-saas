package com.goldsaas.gold_saas.identity;

public record LoginResponse(String token, boolean mustChangePassword, long expiresInSeconds) {}