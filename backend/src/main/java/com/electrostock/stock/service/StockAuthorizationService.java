package com.electrostock.stock.service;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.service.CatalogQueryHelper;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Principal;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Resolves stock writers from a verified principal or an explicitly configured local operator token.
 */
@Service
public class StockAuthorizationService {

    private final byte[] localToken;

    public StockAuthorizationService() {
        this("");
    }

    @Autowired
    public StockAuthorizationService(@Value("${STOCK_LOCAL_OPERATOR_TOKEN:}") String token) {
        if (!token.isEmpty() && !token.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("STOCK_LOCAL_OPERATOR_TOKEN must be a 64-character hex value");
        }
        localToken = token.getBytes(StandardCharsets.UTF_8);
    }

    private static final Set<StockRole> RECEIPT_ROLES =
        EnumSet.of(StockRole.ADMIN, StockRole.STOREKEEPER, StockRole.PROCUREMENT_OFFICER);

    private static final Set<StockRole> INVENTORY_OPERATOR_ROLES =
        EnumSet.of(StockRole.ADMIN, StockRole.STOREKEEPER);

    public StockActor resolveActor(HttpServletRequest request) {
        Principal principal = request.getUserPrincipal();
        if (principal != null) {
            String actorId = CatalogQueryHelper.trimToNull(principal.getName());
            StockRole role = resolvePrincipalRole(request);
            if (actorId == null || role == null) {
                throw new ForbiddenOperationException("A recognized stock operator role is required.");
            }
            return new StockActor(actorId, role);
        }

        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (localToken.length != 0 && "127.0.0.1".equals(request.getLocalAddr())
            && "127.0.0.1".equals(request.getRemoteAddr())
            && authorization != null && authorization.startsWith("Bearer ")
            && MessageDigest.isEqual(localToken, authorization.substring(7).getBytes(StandardCharsets.UTF_8))) {
            return new StockActor("local-stock-operator", StockRole.STOREKEEPER);
        }
        throw new BusinessRuleException(HttpStatus.UNAUTHORIZED, "Stock operator credentials are required.");
    }

    public StockRole authorize(StockMovementType movementType, StockRole role) {
        if (movementType == StockMovementType.ADJUSTMENT) {
            if (role == null || !INVENTORY_OPERATOR_ROLES.contains(role)) {
                throw new ForbiddenOperationException(
                    "Manual stock adjustments require ADMIN or STOREKEEPER authorization."
                );
            }
            return role;
        }

        Set<StockRole> allowed = movementType == StockMovementType.RECEIPT
            ? RECEIPT_ROLES
            : INVENTORY_OPERATOR_ROLES;
        if (role == null || !allowed.contains(role)) {
            throw new ForbiddenOperationException(
                "Role " + role + " is not authorized to record " + movementType + " stock movements."
            );
        }
        return role;
    }

    private static StockRole resolvePrincipalRole(HttpServletRequest request) {
        if (request.getUserPrincipal() == null) {
            return null;
        }
        for (StockRole candidate : StockRole.values()) {
            if (request.isUserInRole(candidate.name()) || request.isUserInRole("ROLE_" + candidate.name())) {
                return candidate;
            }
        }
        return null;
    }
}
