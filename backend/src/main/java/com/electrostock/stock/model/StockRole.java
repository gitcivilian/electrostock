package com.electrostock.stock.model;

import com.electrostock.catalog.exception.ForbiddenOperationException;
import java.util.Locale;

public enum StockRole {
    ADMIN,
    STOREKEEPER,
    PROCUREMENT_OFFICER,
    REQUESTER;

    public static StockRole fromValue(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return null;
        }
        String normalized = rawRole.trim()
            .toUpperCase(Locale.ROOT)
            .replace('-', '_');
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring("ROLE_".length());
        }
        if ("ADMINISTRATOR".equals(normalized)) {
            return ADMIN;
        }
        try {
            return StockRole.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new ForbiddenOperationException("Unrecognized role '" + rawRole + "'.");
        }
    }
}
