package com.electrostock.auth;

import com.electrostock.catalog.exception.CatalogExceptionHandler;
import com.electrostock.stock.model.StockRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@Import({SecurityConfiguration.class, AccountService.class, CatalogExceptionHandler.class})
class AccountSecurityTest {
    private static final String TEST_PASSWORD = "only used in tests";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @MockitoBean AccountRepository accounts;
    @MockitoBean MongoTemplate mongo;

    private Account admin;

    @BeforeEach
    void setUp() {
        admin = new Account("admin", "Administrator", passwords.encode(TEST_PASSWORD), StockRole.ADMIN);
        when(accounts.findById("admin")).thenReturn(Optional.of(admin));
    }

    @Test
    void loginRotatesSessionAndCsrfAndLogoutRevokesAccess() throws Exception {
        var session = new MockHttpSession();
        String originalSessionId = session.getId();
        String oldToken = csrf(session);

        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new AccountController.Login("admin", TEST_PASSWORD))))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN", oldToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new AccountController.Login(" ADMIN ", TEST_PASSWORD))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());

        assertThat(session.getId()).isNotEqualTo(originalSessionId);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("admin"));
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", oldToken))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", csrf(session)))
            .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void deniesAnonymousAndInvalidCredentials() throws Exception {
        mvc.perform(get("/api/components")).andExpect(status().isUnauthorized());
        var session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN", csrf(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new AccountController.Login("admin", "incorrect"))))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Incorrect username or password."));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void securesCatalogStockAndAdminRoutesAndUsesLatestRole() throws Exception {
        var session = new MockHttpSession();
        var buyer = new Account("buyer", "Buyer", admin.passwordHash(), StockRole.PROCUREMENT_OFFICER);
        when(accounts.findById("buyer")).thenReturn(Optional.of(buyer));
        login(session, "buyer");
        String token = csrf(session);

        mvc.perform(get("/api/admin/users").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/components").session(session).header("X-CSRF-TOKEN", token))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/stock/issues").session(session).header("X-CSRF-TOKEN", token)
                .header("X-Actor-Role", "ADMIN"))
            .andExpect(status().isForbidden());
        // The stock controller is not part of this slice. 404 means the receipt passed security.
        mvc.perform(post("/api/stock/receipts").session(session).header("X-CSRF-TOKEN", token))
            .andExpect(status().isNotFound());

        when(accounts.findById("buyer")).thenReturn(Optional.of(
            new Account("buyer", "Buyer", admin.passwordHash(), StockRole.REQUESTER)));
        mvc.perform(post("/api/stock/receipts").session(session).header("X-CSRF-TOKEN", token))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value("REQUESTER"));
    }

    @Test
    void adminCreatesUserWithHashAndCannotDemoteBootstrapAccount() throws Exception {
        when(accounts.insert(any(Account.class))).thenAnswer(call -> {
            Account account = call.getArgument(0);
            assertThat(account.passwordHash()).isNotEqualTo(TEST_PASSWORD);
            assertThat(passwords.matches(TEST_PASSWORD, account.passwordHash())).isTrue();
            assertThat(account.role()).isEqualTo(StockRole.STOREKEEPER);
            return account;
        });
        var session = new MockHttpSession();
        login(session, "admin");
        String token = csrf(session);
        mvc.perform(post("/api/admin/users").session(session).header("X-CSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                    new AccountController.CreateUser("Operator", "Stock operator", TEST_PASSWORD, StockRole.STOREKEEPER))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("operator"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(patch("/api/admin/users/admin/role").session(session).header("X-CSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"REQUESTER\"}"))
            .andExpect(status().isForbidden());
    }

    private void login(MockHttpSession session, String username) throws Exception {
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN", csrf(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new AccountController.Login(username, TEST_PASSWORD))))
            .andExpect(status().isOk());
    }

    private String csrf(MockHttpSession session) throws Exception {
        JsonNode response = json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(response.get("headerName").asText()).isEqualTo("X-CSRF-TOKEN");
        return response.get("token").asText();
    }
}
