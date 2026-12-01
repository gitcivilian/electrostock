package com.electrostock.stock.model;

import com.electrostock.catalog.exception.BusinessRuleException;
import java.util.Locale;
import org.springframework.http.HttpStatus;

public enum StockMovementType {
    RECEIPT,
    ISSUE,
    RETURN,
    ADJUSTMENT;

    public static StockMovementType fromParam(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return StockMovementType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                HttpStatus.BAD_REQUEST,
                "Invalid movementType '" + value + "'. Allowed values: RECEIPT, ISSUE, RETURN, ADJUSTMENT."
            );
        }
    }
}
