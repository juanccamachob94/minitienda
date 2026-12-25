package com.minitienda.orders.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String inventoryUrl, Outbox outbox) {
    public record Outbox(long pollIntervalsMs, int batchSize) {}
}
