package com.electrostock.auth;

import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.stock.model.StockRole;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "STOCK_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(properties = "spring.data.mongodb.uri=${STOCK_TEST_MONGODB_URI}")
class AccountMongoTest {
    @Autowired AccountRepository accounts;
    @Autowired AccountService service;
    @Autowired PasswordEncoder passwords;

    @Test
    void accountIsStoredByCanonicalUsernameAndProfileAndRoleUpdatesPreserveCredentials() {
        String username = UUID.randomUUID().toString();
        String password = UUID.randomUUID().toString();
        try {
            service.create(username, "Operator", password, StockRole.REQUESTER);
            assertThatThrownBy(() -> service.create(username, "Duplicate", password, StockRole.ADMIN))
                .isInstanceOf(DuplicateResourceException.class);

            assertThat(service.changeDisplayName(username, "New display name").displayName()).isEqualTo("New display name");
            assertThat(service.changeRole("admin", username, StockRole.STOREKEEPER).role()).isEqualTo(StockRole.STOREKEEPER);

            Account saved = accounts.findById(username).orElseThrow();
            assertThat(saved.displayName()).isEqualTo("New display name");
            assertThat(saved.passwordHash()).isNotEqualTo(password);
            assertThat(passwords.matches(password, saved.passwordHash())).isTrue();
            assertThat(service.loadUserByUsername(username).getAuthorities()).extracting("authority")
                .containsExactly("ROLE_STOREKEEPER");
        } finally {
            accounts.deleteById(username);
        }
    }
}
