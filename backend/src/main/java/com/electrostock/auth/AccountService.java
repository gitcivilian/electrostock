package com.electrostock.auth;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.exception.ResourceNotFoundException;
import com.electrostock.stock.model.StockRole;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AccountService implements UserDetailsService {
    static final String BOOTSTRAP_USERNAME = "admin";
    static final String USERNAME_PATTERN = "[a-z0-9][a-z0-9._-]{2,39}";
    private final AccountRepository accounts;
    private final MongoTemplate mongo;
    private final PasswordEncoder passwords;

    public AccountService(AccountRepository accounts, MongoTemplate mongo, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.mongo = mongo;
        this.passwords = passwords;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        Account account = accounts.findById(normalize(username))
            .orElseThrow(() -> new UsernameNotFoundException("Account not found."));
        return User.withUsername(account.username()).password(account.passwordHash()).roles(account.role().name()).build();
    }

    Account profile(String username) {
        return accounts.findById(username).orElseThrow(() -> new ResourceNotFoundException("Account not found."));
    }

    List<Account> list() {
        return accounts.findAll(Sort.by("username"));
    }

    Account create(String username, String displayName, String password, StockRole role) {
        String key = normalize(username);
        if (!key.matches(USERNAME_PATTERN) || BOOTSTRAP_USERNAME.equals(key) || "local-stock-operator".equals(key)) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST,
                "Use a non-reserved username of 3 to 40 letters, digits, dots, underscores or hyphens, starting with a letter or digit.");
        }
        try {
            return insert(key, displayName, password, role);
        } catch (DuplicateKeyException ex) {
            throw new DuplicateResourceException("That username is already in use.");
        }
    }

    void bootstrap(String password) {
        if (password.isEmpty() || accounts.existsById(BOOTSTRAP_USERNAME)) return;
        try {
            insert(BOOTSTRAP_USERNAME, "Administrator", password, StockRole.ADMIN);
        } catch (DuplicateKeyException ex) {
            // Another instance created the bootstrap account first.
        }
    }

    Account changeRole(String actor, String username, StockRole role) {
        String key = normalize(username);
        if (key.equals(actor) || key.equals(BOOTSTRAP_USERNAME)) {
            throw new ForbiddenOperationException("You cannot change your own role or the bootstrap administrator's role.");
        }
        return update(key, new Update().set("role", role));
    }

    Account changeDisplayName(String username, String displayName) {
        return update(username, new Update().set("displayName", displayName.strip()));
    }

    private Account update(String username, Update update) {
        Account result = mongo.findAndModify(Query.query(Criteria.where("_id").is(username)), update,
            FindAndModifyOptions.options().returnNew(true), Account.class);
        if (result == null) throw new ResourceNotFoundException("Account not found.");
        return result;
    }

    private Account insert(String username, String displayName, String password, StockRole role) {
        if (password.isBlank() || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Use a password with at least 12 characters and at most 72 UTF-8 bytes.");
        }
        return accounts.insert(new Account(username, displayName.strip(), passwords.encode(password), role));
    }

    private static String normalize(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }
}
