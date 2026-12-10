package com.minitienda.inventory.product;

public class ProductNotFoundException extends RuntimeException {
    public ProductNotFoundException(String sku) {
        super("El producto " + sku + " no existe");
    }
}
