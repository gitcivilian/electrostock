package com.electrostock.auth;

import com.electrostock.stock.model.StockRole;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.MongoId;

@Document(collection = "users")
public record Account(@MongoId String username, String displayName, String passwordHash, StockRole role) {}
