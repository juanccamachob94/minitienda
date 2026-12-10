package com.minitienda.inventory.product;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {
    // Datos fijos por ahora. Después vendrán de Oracle.
    private final List<Product> products = List.of(
        new Product("KB-001", "Teclado mecánico", "Switches rojos, distribución en español",
            "Periféricos", new BigDecimal("1299"), 50, 0),
        new Product("MON-32", "Monitor 32\" 4K", "Panel IPS, 60 Hz",
            "Monitores", new BigDecimal("8999"), 2, 0),
        new Product("LTD-001", "Teclado edición limitada", "Edición de colección",
            "Periféricos", new BigDecimal("3999"), 0, 0));

    public List<Product> findAll() {
        return products;
    }

    public Product findBySku(String sku) {
        return products.stream()
            .filter(product -> product.sku().equals(sku))
            .findFirst()
            .orElseThrow(() -> new ProductNotFoundException(sku));
    }
}
