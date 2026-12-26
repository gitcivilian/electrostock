package com.electrostock.stock.service;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.service.CatalogQueryHelper;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Resolves stock writers from the authenticated session.
 */
@Service
public class StockAuthorizationService {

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

        throw new BusinessRuleException(HttpStatus.UNAUTHORIZED, "Sign in to record stock movements.");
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
