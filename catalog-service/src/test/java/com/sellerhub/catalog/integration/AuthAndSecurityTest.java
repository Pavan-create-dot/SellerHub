package com.sellerhub.catalog.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sellerhub.catalog.dto.CreateProductRequest;
import com.sellerhub.catalog.dto.CreateSellerRequest;
import com.sellerhub.catalog.dto.LoginRequest;
import com.sellerhub.catalog.dto.RegisterRequest;
import com.sellerhub.catalog.dto.UpdateProductRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthAndSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        String email = uniqueEmail();
        registerSeller(email, "CorrectPass123!", "Test Seller");

        LoginRequest badLogin = new LoginRequest(email, "WrongPass999!");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badLogin)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_withMissingToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/sellers/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/sellers/me")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminEndpoint_withSellerRole_returns403() throws Exception {
        String sellerToken = registerSeller(uniqueEmail(), "Password123!", "Seller One");

        mockMvc.perform(get("/api/v1/admin/sellers")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void product_ownedByAnotherSeller_cannotBeViewedUpdatedOrSubmitted() throws Exception {
        String adminToken = loginAdmin();
        String sellerAToken = registerSeller(uniqueEmail(), "Password123!", "Seller A");
        String sellerBToken = registerSeller(uniqueEmail(), "Password123!", "Seller B");

        String sellerAId = createAndApproveSeller(sellerAToken, adminToken, "Store A");
        createAndApproveSeller(sellerBToken, adminToken, "Store B");

        CreateProductRequest createReq = new CreateProductRequest(
                "Seller A Item", "Private item", "ELECTRONICS",
                new BigDecimal("19.99"), "SKU-" + UUID.randomUUID().toString().substring(0, 6), 5
        );
        MvcResult createResult = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sellerId").value(sellerAId))
                .andReturn();

        String productId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

        // Seller B cannot view Seller A's product
        mockMvc.perform(get("/api/v1/products/" + productId)
                        .header("Authorization", "Bearer " + sellerBToken))
                .andExpect(status().isForbidden());

        // Seller B cannot modify Seller A's product
        UpdateProductRequest updateReq = new UpdateProductRequest(
                "Hacked", "Hacked", "ELECTRONICS", new BigDecimal("1.00"), 1
        );
        mockMvc.perform(put("/api/v1/products/" + productId)
                        .header("Authorization", "Bearer " + sellerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden());

        // Seller B cannot submit Seller A's product
        mockMvc.perform(patch("/api/v1/products/" + productId + "/submit")
                        .header("Authorization", "Bearer " + sellerBToken))
                .andExpect(status().isForbidden());
    }

    private String uniqueEmail() {
        return "seller-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private String registerSeller(String email, String password, String fullName) throws Exception {
        RegisterRequest req = new RegisterRequest(email, password, fullName);
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("SELLER"))
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private String loginAdmin() throws Exception {
        LoginRequest req = new LoginRequest("admin@sellerhub.local", "test-only-admin-password");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private String createAndApproveSeller(String sellerToken, String adminToken, String businessName) throws Exception {
        CreateSellerRequest req = new CreateSellerRequest(businessName, "Desc", "contact@example.com");
        MvcResult res = mockMvc.perform(post("/api/v1/sellers")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        String sellerId = json.get("id").asText();

        mockMvc.perform(patch("/api/v1/admin/sellers/" + sellerId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        return sellerId;
    }
}
