package com.goldsaas.gold_saas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class PlatformHierarchyTest {
    @Autowired MockMvc mvc;

    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern USER_ID = Pattern.compile("\"userId\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern TEMP = Pattern.compile("\"temporaryPassword\"\\s*:\\s*\"([^\"]+)\"");
    private static final String NEW_PWD = "NewPassw0rd!2026";

    private String dev;

    @BeforeEach
    void setUp() throws Exception {
        dev = token("developer@test.com", "Password123!");
    }

    @Test
    void developpeurCreeEntrepriseBureauxEtProprietaire() throws Exception {
        String cid = createCompany();
        createBranch(cid, "BKO", "Bamako", "ML", "XOF", 201);
        createBranch(cid, "BKO2", "Bamako 2", "ML", "XOF", 201);   // 2e bureau dans le même pays
        createBranch(cid, "BKO", "Doublon", "ML", "XOF", 409);     // code déjà pris dans l'entreprise
        createBranch(cid, "X1", "Test", "ML", "ABC", 400);         // devise invalide
        createBranch(cid, "X2", "Test", "ZZ", "XOF", 400);         // pays invalide
        createBranch(cid, "DXB", "Dubai", "AE", "AED", 201);       // autre pays, même entreprise
    }

    @Test
    void seulLeDeveloppeurAccedeALaPlateforme() throws Exception {
        String body = "{\"legalName\":\"Intrus\"}";
        send("/api/v1/platform/companies", token("alpha-owner@test.com", "Password123!"), body, 403);
        send("/api/v1/platform/companies", token("alpha-agent-bamako@test.com", "Password123!"), body, 403);
        mvc.perform(post("/api/v1/platform/companies").contentType(JSON).content(body))
                .andExpect(status().isUnauthorized());
        fetch("/api/v1/customers", dev, 403);   // le développeur n'a pas accès aux données métier par défaut
    }

    @Test
    void premiereConnexionImposeLeChangementDeMotDePasse() throws Exception {
        String cid = createCompany();
        createBranch(cid, "BKO", "Bamako", "ML", "XOF", 201);
        String email = "owner-" + uniq() + "@test.com";
        String temp = createOwner(cid, email);

        String json = loginJson(email, temp, 200);
        assertTrue(json.contains("\"mustChangePassword\":true"));
        String t = find(TOKEN, json);
        fetch("/api/v1/branches", t, 403);   // rien d'autre n'est permis avant le changement

        send("/api/v1/auth/change-password", t,
                "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temp, NEW_PWD), 200);
        loginJson(email, temp, 401);          // l'ancien mot de passe ne marche plus
        fetch("/api/v1/branches", token(email, NEW_PWD), 200);
    }

    @Test
    void hierarchieEtAntiElevationDePrivileges() throws Exception {
        String cid = createCompany();
        createBranch(cid, "BKO", "Bamako", "ML", "XOF", 201);
        createBranch(cid, "BKO2", "Bamako 2", "ML", "XOF", 201);
        String ownerEmail = "owner-" + uniq() + "@test.com";
        String owner = activate(ownerEmail, createOwner(cid, ownerEmail));
        String branches = fetch("/api/v1/branches", owner, 200);
        String bko = branchId(branches, "Bamako");
        String bko2 = branchId(branches, "Bamako 2");

        send("/api/v1/users", owner, userBody(mail(), "OWNER", bko, ""), 403);    // pas d'égal ni de supérieur

        String mgrEmail = mail();
        String mgrJson = send("/api/v1/users", owner, userBody(mgrEmail, "MANAGER", bko, ""), 201);
        String mgrId = find(USER_ID, mgrJson);
        String mgr = activate(mgrEmail, find(TEMP, mgrJson));

        send("/api/v1/users", mgr, userBody(mail(), "AGENT", bko, ""), 403);      // pas le droit USER_MANAGE

        // le propriétaire accorde USER_MANAGE à ce responsable uniquement
        replace("/api/v1/users/" + mgrId + "/access", owner,
                "{\"branchIds\":[\"%s\"],\"extraPermissions\":[\"USER_MANAGE\"]}".formatted(bko), 200);
        mgr = token(mgrEmail, NEW_PWD);   // nouveau token : il porte les nouveaux droits

        send("/api/v1/users", mgr, userBody(mail(), "AGENT", bko, ""), 201);
        send("/api/v1/users", mgr, userBody(mail(), "AGENT", bko2, ""), 403);     // bureau hors de son périmètre
        send("/api/v1/users", mgr, userBody(mail(), "AGENT", bko, "\"PLATFORM_COMPANY_MANAGE\""), 403); // droit qu'il n'a pas
        send("/api/v1/users", mgr, userBody(mail(), "MANAGER", bko, ""), 403);    // même niveau que lui
    }

    @Test
    void entrepriseSuspendueEstBloqueeImmediatement() throws Exception {
        String cid = createCompany();
        createBranch(cid, "BKO", "Bamako", "ML", "XOF", 201);
        String email = "owner-" + uniq() + "@test.com";
        String owner = activate(email, createOwner(cid, email));
        fetch("/api/v1/customers", owner, 200);

        send("/api/v1/platform/companies/" + cid + "/status", dev, "{\"status\":\"SUSPENDED\"}", 200);

        fetch("/api/v1/customers", owner, 403);      // token encore valide, mais l'entreprise est suspendue
        loginJson(email, NEW_PWD, 401);              // et plus de nouvelle connexion
    }

    // ---------- helpers ----------

    private String createCompany() throws Exception {
        return find(ID, send("/api/v1/platform/companies", dev,
                "{\"legalName\":\"Gamma Gold " + uniq() + "\"}", 201));
    }

    private void createBranch(String cid, String code, String name, String country, String currency, int expected)
            throws Exception {
        send("/api/v1/platform/companies/" + cid + "/branches", dev,
                ("{\"code\":\"%s\",\"name\":\"%s\",\"countryCode\":\"%s\","
                        + "\"timezone\":\"Africa/Bamako\",\"baseCurrency\":\"%s\"}").formatted(code, name, country, currency),
                expected);
    }

    private String createOwner(String cid, String email) throws Exception {
        return find(TEMP, send("/api/v1/platform/companies/" + cid + "/owners", dev,
                "{\"email\":\"%s\",\"fullName\":\"Owner Test\"}".formatted(email), 201));
    }

    private String activate(String email, String temp) throws Exception {
        String t = find(TOKEN, loginJson(email, temp, 200));
        send("/api/v1/auth/change-password", t,
                "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temp, NEW_PWD), 200);
        return token(email, NEW_PWD);
    }

    private String userBody(String email, String role, String branchId, String extra) {
        return "{\"email\":\"%s\",\"fullName\":\"Test User\",\"role\":\"%s\",\"branchIds\":[\"%s\"],\"extraPermissions\":[%s]}"
                .formatted(email, role, branchId, extra);
    }

    private String loginJson(String email, String pwd, int expected) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, pwd)))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String token(String email, String pwd) throws Exception {
        return find(TOKEN, loginJson(email, pwd, 200));
    }

    private String send(String url, String tk, String body, int expected) throws Exception {
        return mvc.perform(post(url).header("Authorization", "Bearer " + tk).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String replace(String url, String tk, String body, int expected) throws Exception {
        return mvc.perform(put(url).header("Authorization", "Bearer " + tk).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String fetch(String url, String tk, int expected) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + tk))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String branchId(String json, String name) {
        Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"code\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"name\"\\s*:\\s*\""
                + Pattern.quote(name) + "\"").matcher(json);
        assertTrue(m.find(), "bureau introuvable : " + name);
        return m.group(1);
    }

    private String find(Pattern p, String json) {
        Matcher m = p.matcher(json);
        assertTrue(m.find(), "motif introuvable dans : " + json);
        return m.group(1);
    }

    private String mail() { return "user-" + uniq() + "@test.com"; }
    private String uniq() { return UUID.randomUUID().toString().substring(0, 10); }
}