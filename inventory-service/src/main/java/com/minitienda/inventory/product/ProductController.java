package com.minitienda.inventory.product;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

// Nuevo:
import org.springframework.web.bind.annotation.PathVariable;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;

import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService productService;

    // Inyección por constructor: Spring pasa aquí el bean ProductService
    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    // GET /api/products -> catálogo completo
    // GET /api/products?sku=A&sku=B -> sólo esos SKU
    @GetMapping
    public List<Product> findAll(@RequestParam(name = "sku", required = false) List<String> skus) {
        return productService.findAll(skus);
    }

    @GetMapping("/{sku}")
    public Product findBySku(@PathVariable String sku) {
        return productService.findBySku(sku);
    }

    @PostMapping("/{sku}/restock")
    public Product restock(
        @PathVariable String sku,
        @Valid @RequestBody RestockRequest request
    ) {
        return productService.restock(sku, request.quantity());
    }
}
