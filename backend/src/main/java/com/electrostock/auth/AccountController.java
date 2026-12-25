package com.electrostock.auth;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.stock.model.StockRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AccountController {
    private final AccountService accounts;
    private final AuthenticationManager authentication;
    private final HttpSessionSecurityContextRepository sessions;
    private final HttpSessionCsrfTokenRepository csrf;

    public AccountController(AccountService accounts, AuthenticationManager authentication,
                             HttpSessionSecurityContextRepository sessions, HttpSessionCsrfTokenRepository csrf) {
        this.accounts = accounts;
        this.authentication = authentication;
        this.sessions = sessions;
        this.csrf = csrf;
    }

    @GetMapping("/auth/csrf")
    CsrfResponse csrfToken(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/auth/login")
    AccountView login(@Valid @RequestBody Login input, HttpServletRequest request, HttpServletResponse response) {
        try {
            if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) throw new BadCredentialsException("Invalid password.");
            var user = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(input.username(), input.password()));
            AccountView account = AccountView.from(accounts.profile(user.getName()));
            request.getSession();
            request.changeSessionId();
            csrf.saveToken(null, request, response);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(user);
            SecurityContextHolder.setContext(context);
            sessions.saveContext(context, request, response);
            return account;
        } catch (BadCredentialsException ex) {
            throw new BusinessRuleException(HttpStatus.UNAUTHORIZED, "Incorrect username or password.");
        }
    }

    @GetMapping("/auth/me")
    AccountView me(Principal principal) {
        return AccountView.from(accounts.profile(principal.getName()));
    }

    @PatchMapping("/auth/me")
    AccountView updateProfile(Principal principal, @Valid @RequestBody DisplayName input) {
        return AccountView.from(accounts.changeDisplayName(principal.getName(), input.displayName()));
    }

    @GetMapping("/admin/users")
    List<AccountView> users() {
        return accounts.list().stream().map(AccountView::from).toList();
    }

    @PostMapping("/admin/users")
    @ResponseStatus(HttpStatus.CREATED)
    AccountView create(@Valid @RequestBody CreateUser input) {
        return AccountView.from(accounts.create(input.username(), input.displayName(), input.password(), input.role()));
    }

    @PatchMapping("/admin/users/{username}/role")
    AccountView role(Principal principal, @PathVariable String username, @Valid @RequestBody RoleChange input) {
        return AccountView.from(accounts.changeRole(principal.getName(), username, input.role()));
    }

    record CsrfResponse(String headerName, String token) {}
    record Login(@NotBlank @Size(max = 80) String username, @NotBlank @Size(max = 72) String password) {}
    record DisplayName(@NotBlank @Size(max = 80) String displayName) {}
    record CreateUser(@NotBlank @Size(max = 40) String username, @NotBlank @Size(max = 80) String displayName,
                      @NotBlank @Size(min = 12, max = 72) String password, @NotNull StockRole role) {}
    record RoleChange(@NotNull StockRole role) {}
    record AccountView(String username, String displayName, StockRole role) {
        static AccountView from(Account account) {
            return new AccountView(account.username(), account.displayName(), account.role());
        }
    }
}
