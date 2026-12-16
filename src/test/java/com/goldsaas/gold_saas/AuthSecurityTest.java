package com.goldsaas.gold_saas;

import com.goldsaas.gold_saas.identity.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class AuthSecurityTest extends ApiTestSupport {

    private static final Pattern REFRESH = Pattern.compile("refresh_token=([^;]*)");
    private static final Pattern USER_ID = Pattern.compile("\"userId\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern TEMP = Pattern.compile("\"temporaryPassword\"\\s*:\\s*\"([^\"]+)\"");
    private static final String NEW_PWD = "NewPassw0rd!2026";

    @Autowired JdbcClient jdbc;

    private record Session(String access, String refresh, String body) {}

    private record Tenant(String companyId, String ownerEmail, String ownerId, String tempPassword) {}

    @Test
    void laConnexionEmetUnJetonCourtEtUnCookieDeRenouvellementProtege() throws Exception {
        MvcResult r = rawLogin("alpha-owner@test.com", "Password123!", 200);
        String body = r.getResponse().getContentAsString();
        assertTrue(body.contains("\"expiresInSeconds\":600"), body);          // 10 minutes
        assertFalse(body.contains("refresh"), body);                           // jamais dans le corps
        String cookie = setCookie(r);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Strict"), cookie);
        assertTrue(cookie.contains("Path=/api/v1/auth"), cookie);
    }

    @Test
    void leRenouvellementTourneEtUnRejeuTardifRevoqueLaSession() throws Exception {
        Session s1 = login("alpha-owner@test.com", "Password123!");
        Session s2 = session(rawRefresh(s1.refresh(), 200));
        assertNotEquals(s1.refresh(), s2.refresh());
        fetch("/api/v1/branches", s2.access(), 200);

        rawRefresh(s1.refresh(), 401);                              // double soumission immédiate : refusée, sans sanction
        Session s3 = session(rawRefresh(s2.refresh(), 200));        // la session est toujours vivante

        jdbc.sql("UPDATE refresh_tokens SET used_at = now() - interval '1 minute' WHERE token_hash = :h")
                .param("h", RefreshTokenService.hash(s1.refresh())).update();
        rawRefresh(s1.refresh(), 401);                              // rejeu tardif : vol probable
        rawRefresh(s3.refresh(), 401);                              // toute la session est révoquée

        rawRefresh(null, 401);
        rawRefresh("jeton-invente", 401);
    }

    @Test
    void laDeconnexionRevoqueLaSession() throws Exception {
        Session s = login("alpha-owner@test.com", "Password123!");
        MvcResult out = mvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("refresh_token", s.refresh())))
                .andExpect(status().isNoContent()).andReturn();
        assertTrue(setCookie(out).contains("Max-Age=0"), setCookie(out));
        rawRefresh(s.refresh(), 401);
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isNoContent());   // sans cookie : sans effet
    }

    @Test
    void changerDeMotDePasseFermeLesAutresSessions() throws Exception {
        Tenant t = newTenant();
        Session a = activate(t.ownerEmail(), t.tempPassword());
        Session b = login(t.ownerEmail(), NEW_PWD);

        Session b2 = session(rawChangePassword(b.access(), NEW_PWD, "AutreMotDePasse!2027", 200));
        rawRefresh(a.refresh(), 401);
        rawRefresh(b.refresh(), 401);
        rawRefresh(b2.refresh(), 200);
        rawLogin(t.ownerEmail(), NEW_PWD, 401);                     // l'ancien mot de passe ne marche plus
    }

    @Test
    void cinqEchecsBloquentLeCompteSansRevelerSonExistence() throws Exception {
        Tenant t = newTenant();
        activate(t.ownerEmail(), t.tempPassword());

        for (int i = 0; i < 5; i++) rawLogin(t.ownerEmail(), "Mauvais-Mot-De-Passe-1", 401);
        String locked = rawLogin(t.ownerEmail(), NEW_PWD, 401).getResponse().getContentAsString();   // bon mot de passe : refusé
        String unknown = rawLogin("inconnu-" + uniq() + "@test.com", "Mauvais-Mot-De-Passe-1", 401)
                .getResponse().getContentAsString();
        assertTrue(locked.contains("Identifiants invalides"), locked);
        assertTrue(unknown.contains("Identifiants invalides"), unknown);              // même message : pas d'énumération

        assertEquals(5, attempts(t.ownerEmail()));
        jdbc.sql("UPDATE users SET locked_until = now() - interval '1 minute' WHERE email = :e")
                .param("e", t.ownerEmail()).update();                                   // le temps passe
        rawLogin(t.ownerEmail(), NEW_PWD, 200);
        assertEquals(0, attempts(t.ownerEmail()));
    }

    @Test
    void reinitialisationParLeResponsableEtParLeDeveloppeur() throws Exception {
        Tenant t = newTenant();
        Session owner = activate(t.ownerEmail(), t.tempPassword());
        String bko = branchId(fetch("/api/v1/branches", owner.access(), 200), "Bamako");

        String agentEmail = "agent-" + uniq() + "@test.com";
        String created = send("/api/v1/users", owner.access(), userBody(agentEmail, "AGENT", bko), 201);
        String agentId = find(USER_ID, created);
        Session agent = activate(agentEmail, find(TEMP, created));

        send("/api/v1/users/" + agentId + "/reset-password", agent.access(), "", 403);   // pas le droit
        send("/api/v1/users/" + t.ownerId() + "/reset-password", owner.access(), "", 403); // pas soi-même

        String reset = send("/api/v1/users/" + agentId + "/reset-password", owner.access(), "", 200);
        String temp2 = find(TEMP, reset);
        rawLogin(agentEmail, NEW_PWD, 401);
        assertTrue(login(agentEmail, temp2).body().contains("\"mustChangePassword\":true"));
        rawRefresh(agent.refresh(), 401);                                               // anciennes sessions fermées

        String dev = login("developer@test.com");
        String devReset = send("/api/v1/platform/companies/" + t.companyId() + "/owners/" + t.ownerId()
                + "/reset-password", dev, "", 200);
        assertTrue(login(t.ownerEmail(), find(TEMP, devReset)).body().contains("\"mustChangePassword\":true"));
        rawRefresh(owner.refresh(), 401);
    }

    @Test
    void uneEntrepriseSuspendueNePeutPlusRenouvelerSaSession() throws Exception {
        Tenant t = newTenant();
        Session owner = activate(t.ownerEmail(), t.tempPassword());
        send("/api/v1/platform/companies/" + t.companyId() + "/status", login("developer@test.com"),
                "{\"status\":\"SUSPENDED\"}", 200);
        rawRefresh(owner.refresh(), 401);
    }

    @Test
    void desactiverUnUtilisateurFermeSesSessions() throws Exception {
        Tenant t = newTenant();
        Session owner = activate(t.ownerEmail(), t.tempPassword());
        String bko = branchId(fetch("/api/v1/branches", owner.access(), 200), "Bamako");
        String agentEmail = "agent-" + uniq() + "@test.com";
        String created = send("/api/v1/users", owner.access(), userBody(agentEmail, "AGENT", bko), 201);
        Session agent = activate(agentEmail, find(TEMP, created));

        send("/api/v1/users/" + find(USER_ID, created) + "/status", owner.access(), "{\"status\":\"DISABLED\"}", 200);
        rawRefresh(agent.refresh(), 401);
        rawLogin(agentEmail, NEW_PWD, 401);
    }

    @Test
    void lesDroitsSontRelusAuRenouvellement() throws Exception {
        Tenant t = newTenant();
        Session owner = activate(t.ownerEmail(), t.tempPassword());
        String bko = branchId(fetch("/api/v1/branches", owner.access(), 200), "Bamako");

        String managerEmail = "manager-" + uniq() + "@test.com";
        String created = send("/api/v1/users", owner.access(), userBody(managerEmail, "MANAGER", bko), 201);
        String managerId = find(USER_ID, created);
        Session m = activate(managerEmail, find(TEMP, created));
        send("/api/v1/users", m.access(), userBody("a-" + uniq() + "@test.com", "AGENT", bko), 403);

        replace("/api/v1/users/" + managerId + "/access", owner.access(),
                "{\"branchIds\":[\"%s\"],\"extraPermissions\":[\"USER_MANAGE\"]}".formatted(bko), 200);

        send("/api/v1/users", m.access(), userBody("b-" + uniq() + "@test.com", "AGENT", bko), 403);   // ancien jeton
        Session m2 = session(rawRefresh(m.refresh(), 200));                                            // jeton renouvelé
        send("/api/v1/users", m2.access(), userBody("c-" + uniq() + "@test.com", "AGENT", bko), 201);
    }

    @Test
    void laPolitiqueDeMotDePasseEstAppliquee() throws Exception {
        Tenant t = newTenant();
        String access = login(t.ownerEmail(), t.tempPassword()).access();
        String local = t.ownerEmail().substring(0, t.ownerEmail().indexOf('@'));

        rawChangePassword(access, t.tempPassword(), "Court1!", 400);
        rawChangePassword(access, t.tempPassword(), "password123!", 400);
        rawChangePassword(access, t.tempPassword(), "alllowercase1234", 400);
        rawChangePassword(access, t.tempPassword(), "X" + local + "!Z2026", 400);          // contient l'identifiant
        rawChangePassword(access, "Mauvais-Mot-De-Passe-1", NEW_PWD, 403);                  // mot de passe actuel faux
        rawChangePassword(access, t.tempPassword(), NEW_PWD, 200);
    }

    // ---------- helpers ----------

    private MvcResult rawLogin(String email, String pwd, int expected) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, pwd)))
                .andExpect(status().is(expected)).andReturn();
    }

    private MvcResult rawRefresh(String raw, int expected) throws Exception {
        var request = post("/api/v1/auth/refresh");
        if (raw != null) request.cookie(new Cookie("refresh_token", raw));
        return mvc.perform(request).andExpect(status().is(expected)).andReturn();
    }

    private MvcResult rawChangePassword(String access, String current, String next, int expected) throws Exception {
        return mvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + access)
                        .contentType(JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next)))
                .andExpect(status().is(expected)).andReturn();
    }

    private Session login(String email, String pwd) throws Exception {
        return session(rawLogin(email, pwd, 200));
    }

    private Session session(MvcResult r) throws Exception {
        String body = r.getResponse().getContentAsString();
        return new Session(find(TOKEN, body), refreshOf(r), body);
    }


    private String setCookie(MvcResult r) {
        var response = r.getResponse();
        String fromHeader = response.getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("refresh_token=")).findFirst().orElse(null);
        if (fromHeader != null) return fromHeader;
        Cookie c = response.getCookie("refresh_token");            // repli : objet Cookie de MockMvc
        if (c == null) return "";
        return "refresh_token=" + c.getValue() + "; Path=" + c.getPath() + "; Max-Age=" + c.getMaxAge()
                + (c.isHttpOnly() ? "; HttpOnly" : "") + "; SameSite=" + c.getAttribute("SameSite");
    }

    private String refreshOf(MvcResult r) {
        Matcher m = REFRESH.matcher(setCookie(r));
        assertTrue(m.find(), "cookie de renouvellement absent ; en-têtes = " + r.getResponse().getHeaderNames()
                + " ; set-cookie = " + r.getResponse().getHeaders("Set-Cookie")
                + " ; cookies = " + java.util.Arrays.stream(r.getResponse().getCookies()).map(Cookie::getName).toList());
        return m.group(1);
    }
    /** Première connexion avec le mot de passe temporaire, puis choix du mot de passe définitif. */
    private Session activate(String email, String temp) throws Exception {
        Session first = login(email, temp);
        return session(rawChangePassword(first.access(), temp, NEW_PWD, 200));
    }

    private Tenant newTenant() throws Exception {
        String dev = login("developer@test.com");
        String cid = find(ID, send("/api/v1/platform/companies", dev,
                "{\"legalName\":\"Gamma Gold " + uniq() + "\"}", 201));
        send("/api/v1/platform/companies/" + cid + "/branches", dev,
                "{\"code\":\"BKO\",\"name\":\"Bamako\",\"countryCode\":\"ML\",\"timezone\":\"Africa/Bamako\","
                        + "\"baseCurrency\":\"XOF\"}", 201);
        String email = "owner-" + uniq() + "@test.com";
        String json = send("/api/v1/platform/companies/" + cid + "/owners", dev,
                "{\"email\":\"%s\",\"fullName\":\"Owner Test\"}".formatted(email), 201);
        return new Tenant(cid, email, find(USER_ID, json), find(TEMP, json));
    }

    private String userBody(String email, String role, String branchId) {
        return "{\"email\":\"%s\",\"fullName\":\"Test User\",\"role\":\"%s\",\"branchIds\":[\"%s\"],\"extraPermissions\":[]}"
                .formatted(email, role, branchId);
    }

    private int attempts(String email) {
        return jdbc.sql("SELECT failed_login_attempts FROM users WHERE email = :e")
                .param("e", email).query(Integer.class).single();
    }
}