package com.electrostock.auth;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    AuthenticationManager authenticationManager(AccountService accounts, PasswordEncoder passwords) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(accounts);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    @Bean
    HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    HttpSessionCsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    ApplicationRunner bootstrapAdmin(AccountService accounts,
                                    @Value("${ELECTROSTOCK_BOOTSTRAP_ADMIN_PASSWORD:}") String password) {
        return args -> accounts.bootstrap(password);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, HttpSessionSecurityContextRepository sessions,
                                           HttpSessionCsrfTokenRepository csrf, AccountRepository accounts) throws Exception {
        return http
            .securityContext(context -> context.securityContextRepository(sessions))
            .csrf(config -> config.csrfTokenRepository(csrf))
            .requestCache(cache -> cache.disable())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> error(res, 401, "Sign in to continue."))
                .accessDeniedHandler((req, res, ex) -> error(res, 403, "Permission denied or session expired. Refresh and try again.")))
            .logout(logout -> logout.logoutUrl("/api/auth/logout").deleteCookies("JSESSIONID")
                .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .authorizeHttpRequests(routes -> routes
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/api/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/**").authenticated()
                .requestMatchers("/api/components", "/api/components/**", "/api/categories", "/api/categories/**")
                    .hasAnyRole("ADMIN", "STOREKEEPER")
                .requestMatchers(HttpMethod.POST, "/api/stock/receipts", "/api/stock/batch")
                    .hasAnyRole("ADMIN", "STOREKEEPER", "PROCUREMENT_OFFICER")
                .requestMatchers(HttpMethod.POST, "/api/stock/issues", "/api/stock/returns", "/api/stock/adjustments")
                    .hasAnyRole("ADMIN", "STOREKEEPER")
                .requestMatchers(HttpMethod.PATCH, "/api/auth/me").authenticated()
                .anyRequest().denyAll())
            .addFilterBefore(new CurrentRoleFilter(accounts), AuthorizationFilter.class)
            .build();
    }

    private static void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"detail\":\"" + message + "\"}");
    }

    // Re-read the role before authorization so a role change takes effect on the next request.
    private static final class CurrentRoleFilter extends OncePerRequestFilter {
        private final AccountRepository accounts;

        private CurrentRoleFilter(AccountRepository accounts) {
            this.accounts = accounts;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication instanceof UsernamePasswordAuthenticationToken) {
                Optional<Account> account;
                try {
                    account = accounts.findById(authentication.getName());
                } catch (DataAccessException ex) {
                    error(response, 503, "Account storage is temporarily unavailable.");
                    return;
                }
                var current = SecurityContextHolder.createEmptyContext();
                account.ifPresent(value -> current.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    value.username(), null, AuthorityUtils.createAuthorityList("ROLE_" + value.role().name()))));
                if (account.isEmpty() && request.getSession(false) != null) request.getSession(false).invalidate();
                SecurityContextHolder.setContext(current);
            }
            chain.doFilter(request, response);
        }
    }
}
