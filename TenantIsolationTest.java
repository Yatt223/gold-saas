package com.goldsaas.gold_saas;

import org.springframework.beans.factory.annotation.Autowired;

@SpringBootTest
@AutoConfigureMockMvc
class TenantIsolationTest {
    @Autowired
    MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private String login(String email) throws Exception {
        String body = mapper.writeValueAsString(Map.of("email", email, "password", "Password123!"));
        String json = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("token").asText();
    }

    @Test
    void sansToken_401() throws Exception {
        mvc.perform(get("/api/v1/branches")).andExpect(status().isUnauthorized());
    }

    @Test
    void alphaNeVoitQueSesAgences() throws Exception {
        String token = login("alpha-owner@test.com");
        mvc.perform(get("/api/v1/branches").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Bamako"));
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void alphaNePeutPasLireUneAgenceDeBeta() throws Exception {
        String alpha = login("alpha-owner@test.com");
        String beta = login("beta-owner@test.com");

        String betaList = mvc.perform(get("/api/v1/branches").header("Authorization", "Bearer " + beta))
                .andReturn().getResponse().getContentAsString();
        String betaBranchId = mapper.readTree(betaList).get(0).get("id").asText();

        mvc.perform(get("/api/v1/branches/" + betaBranchId).header("Authorization", "Bearer " + alpha))
                .andExpect(status().isNotFound());
    }
}