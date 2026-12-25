package com.minitienda.orders.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String inventoryUrl, Topics topics, Outbox outbox) {
    public record Topics(String inventoryResults) {}
    public record Outbox(long pollIntervalsMs, int batchSize) {}
}
