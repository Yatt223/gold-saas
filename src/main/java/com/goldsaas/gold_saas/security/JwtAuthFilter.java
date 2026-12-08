package com.goldsaas.gold_saas.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims c = jwtService.parse(header.substring(7));
                String cid = c.get("companyId", String.class);
                AuthUser principal = new AuthUser(UUID.fromString(c.getSubject()),
                        cid == null ? null : UUID.fromString(cid));
                List<?> raw = c.get("authorities", List.class);
                List<SimpleGrantedAuthority> auths = raw.stream()
                        .map(a -> new SimpleGrantedAuthority(a.toString())).toList();
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(principal, null, auths));
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();   // token invalide : non authentifié → 401
            }
        }
        chain.doFilter(req, res);
    }
}