package com.goldsaas.gold_saas.identity;

import jakarta.servlet.http.HttpServletRequest;

public record ClientInfo(String userAgent, String ip) {
    public static ClientInfo of(HttpServletRequest r) {
        return new ClientInfo(cut(r.getHeader("User-Agent"), 200), cut(r.getRemoteAddr(), 45));
    }

    private static String cut(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }
}