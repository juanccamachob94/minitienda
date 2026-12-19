package com.minitienda.inventory.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;

// another container
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.dao.DataAccessException;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ProductRepository.class)
// Nuevo:
@Testcontainers
public class ProductRepositoryIT {
    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProductRepository repository;

    @Test
    void elCatalogoTraeLosDiezProductosOrdenados() {
        List<Product> products = repository.findAll();

        assertThat(products).hasSize(10);
        assertThat(products.get(0).category()).isEqualTo("Almacenamiento");
    }

    @Test
    void filtraVariosSkusConIn() {
        List<Product> products = repository.findBySkus(List.of("KB-001", "MS-001", "NOPE"));

        assertThat(products).extracting(Product::sku)
            .containsExactlyInAnyOrder("KB-001", "MS-001");
    }

    @Test
    void findBySkuDevuelveVacioSiNoExiste() {
        assertThat(repository.findBySku("NOPE")).isEmpty();
    }

    @Test
    void restockSumaAlDisponible() {
        int antes = repository.findBySku("KB-001").orElseThrow().available();

        repository.restock("KB-001", 5);

        assertThat(repository.findBySku("KB-001").orElseThrow().available()).isEqualTo(antes + 5);
    }

    @Test
    void restockLanzaNotFoundSiElSkuNoExiste() {
        assertThatThrownBy(() -> repository.restock("NOPE", 5))
            .isInstanceOf(ProductNotFoundException.class)
            .hasMessage("El producto NOPE no existe");
    }

    @Test
    void plsqlRechazaCantidadesNoPositivas() {
        assertThatThrownBy(() -> repository.restock("KB-001", 0))
            .isInstanceOf(DataAccessException.class)
            .hasMessageContaining("ORA-20101");
    }

    @Test
    void restockQuedaRegistradoEnStockMovements() {
        repository.restock("KB-001", 5);

        Integer delta = jdbc.sql(
            """
                SELECT delta_available
                FROM stock_movements
                WHERE sku = 'KB-001'
                ORDER BY id DESC
                FETCH FIRST 1 ROW ONLY
            """
        )
            .query(Integer.class)
            .single();

        assertThat(delta).isEqualTo(5);
    }
}
