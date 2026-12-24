package com.minitienda.orders.inventory;

import java.util.List;
import java.util.Collection;

import org.springframework.stereotype.Component;

import org.springframework.core.ParameterizedTypeReference;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class InventoryClient {
    private static final ParameterizedTypeReference<List<ProductInfo>> PRODUCT_LIST =
        new ParameterizedTypeReference<>() {};

    private final RestClient inventoryRestClient;

    public InventoryClient(RestClient inventoryRestClient) {
        this.inventoryRestClient = inventoryRestClient;
    }

    public List<ProductInfo> findBySkus(Collection<String> skus) {
        try {
            return this.inventoryRestClient.get()
                .uri(uri -> uri.path("/api/products").queryParam("sku", skus).build())
                .retrieve()
                .body(PRODUCT_LIST);
        } catch (RestClientException ex) {
            throw new InventoryUnavailableException("No se pudo consultar el inventario", ex);
        }
    }
}
