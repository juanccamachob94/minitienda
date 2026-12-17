package com.minitienda.inventory.product;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class ProductService {
    private final ProductRepository repository;

    public ProductService(ProductRepository repository) {
        this.repository = repository;
    }

    public List<Product> findAll(List<String> skus) {
        if (skus == null || skus.isEmpty())
            return repository.findAll();
        return repository.findBySkus(skus);
    }

    public Product findBySku(String sku) {
        return repository.findBySku(sku)
                .orElseThrow(() -> new ProductNotFoundException(sku));
    }

    @Transactional
    public Product restock(String sku, int quantity) {
        int updated = repository.restock(sku, quantity);
        if (updated == 0)
            throw new ProductNotFoundException(sku);
        return findBySku(sku);
    }
}
