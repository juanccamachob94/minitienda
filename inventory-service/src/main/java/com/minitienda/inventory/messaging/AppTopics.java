package com.minitienda.inventory.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.topics")
public record AppTopics(String ordersCreated, String inventoryResults) {}
