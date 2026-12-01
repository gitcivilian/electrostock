package com.electrostock.stock.service;

import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.service.CatalogQueryHelper;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Resolves the acting user/role (supporting future Spring Security principals or
 * interim actor headers) and enforces role permissions for stock movements.
 */
@Service
public class StockAuthorizationService {

    public static final String HEADER_ACTOR_ID = "X-Actor-Id";
    public static final String HEADER_ACTOR_ROLE = "X-Actor-Role";

    private static final Set<StockRole> RECEIPT_ROLES =
        EnumSet.of(StockRole.ADMIN, StockRole.STOREKEEPER, StockRole.PROCUREMENT_OFFICER);

    private static final Set<StockRole> INVENTORY_OPERATOR_ROLES =
        EnumSet.of(StockRole.ADMIN, StockRole.STOREKEEPER);

    public StockActor resolveActor(HttpServletRequest request) {
        Principal principal = request.getUserPrincipal();
        String actorId = principal != null
            ? CatalogQueryHelper.trimToNull(principal.getName())
            : CatalogQueryHelper.trimToNull(request.getHeader(HEADER_ACTOR_ID));

        StockRole role = resolvePrincipalRole(request);
        if (role == null) {
            role = StockRole.fromValue(request.getHeader(HEADER_ACTOR_ROLE));
        }

        return new StockActor(actorId != null ? actorId : "system", role);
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

        if (role == null) {
            // Until Member 1 enables Spring Security login, unauthenticated dev calls
            // without a role header run as STOREKEEPER for receipts/issues/returns.
            return StockRole.STOREKEEPER;
        }

        Set<StockRole> allowed = movementType == StockMovementType.RECEIPT
            ? RECEIPT_ROLES
            : INVENTORY_OPERATOR_ROLES;
        if (!allowed.contains(role)) {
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
