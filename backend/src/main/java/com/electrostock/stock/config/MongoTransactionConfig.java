package com.electrostock.stock.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Enables ACID multi-document MongoDB transactions on replica-set deployments
 * (such as MongoDB Atlas) so stock balances and immutable ledger entries
 * commit or roll back atomically.
 */
@Configuration
@ConditionalOnProperty(
    name = "electrostock.mongodb.transactions.enabled",
    havingValue = "true",
    matchIfMissing = true
)
public class MongoTransactionConfig {

    @Bean
    public PlatformTransactionManager transactionManager(MongoDatabaseFactory dbFactory) {
        return new MongoTransactionManager(dbFactory);
    }
}
