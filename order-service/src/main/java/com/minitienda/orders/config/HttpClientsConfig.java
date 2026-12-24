package com.minitienda.orders.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

@Configuration
public class HttpClientsConfig {
    @Bean
    RestClient inventoryRestClient(RestClient.Builder builder, AppProperties props) {
        return builder.baseUrl(props.inventoryUrl()).build();
    }
}
