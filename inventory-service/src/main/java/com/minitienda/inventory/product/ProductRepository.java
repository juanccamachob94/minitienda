package com.minitienda.inventory.product;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;

import org.springframework.dao.DataAccessException;

@Repository
public class ProductRepository {
    private static final String SELECT_CATALOG = """
            SELECT sku, name, description, category, price, available, reserved
              FROM v_catalog
            """;
    private static final int PRODUCT_NOT_FOUND = 20102;

    private final JdbcClient jdbc;

    public ProductRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Product> findAll() {
        return jdbc.sql(SELECT_CATALOG + " ORDER BY category, name")
                .query(Product.class)
                .list();
    }

    public Optional<Product> findBySku(String sku) {
        return jdbc.sql(SELECT_CATALOG + " WHERE sku = :sku")
                .param("sku", sku)
                .query(Product.class)
                .optional();
    }

    public List<Product> findBySkus(List<String> skus) {
        return jdbc.sql(SELECT_CATALOG + " WHERE sku IN (:skus) ORDER BY category, name")
            .param("skus", skus)
            .query(Product.class)
            .list();
    }

    /*
    public int restock(String sku, int quantity) {
        return jdbc.sql("""
            UPDATE stock
                SET available = available + :quantity,
                updated_at = SYSTIMESTAMP
            WHERE sku = :sku
        """)
        .param("sku", sku)
        .param("quantity", quantity)
        .update();
    }
    */

    public void restock(String sku, int quantity) {
        try {
            jdbc.sql("CALL pkg_inventory.restock(:sku, :quantity)")
                .param("sku", sku)
                .param("quantity", quantity)
                .update();
        } catch (DataAccessException ex) {
            if (oracleErrorCode(ex) == PRODUCT_NOT_FOUND)
                throw new ProductNotFoundException(sku);
            throw ex;
        }
    }

    private static int oracleErrorCode(DataAccessException ex) {
        return ex.getCause() instanceof SQLException sql ? sql.getErrorCode() : 0;
    }
}
