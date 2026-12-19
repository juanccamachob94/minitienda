package com.minitienda.inventory.product;

import org.mockito.Mock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.BDDMockito.given;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import static org.mockito.ArgumentMatchers.anyList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.BDDMockito.willThrow;

@ExtendWith(MockitoExtension.class)
public class ProductServiceTest {
    @Mock
    ProductRepository repository;

    ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(repository);
    }

    @Test
    void sinSkusDevuelveElCatalogoCompleto() {
        // given
        given(repository.findAll()).willReturn(List.of(teclado()));

        // when
        List<Product> result = service.findAll(null);

        // then
        assertThat(result).extracting(Product::sku).containsExactly("KB-001");
        verify(repository, never()).findBySkus(anyList());
    }

    @Test
    void conSkusFiltraPorEsosSkus() {
        given(repository.findBySkus(List.of("KB-001"))).willReturn(List.of(teclado()));

        List<Product> result = service.findAll(List.of("KB-001"));

        assertThat(result).hasSize(1);
        verify(repository, never()).findAll();
    }

    @Test
    void lanzaNotFoundSiElSkuNoExiste() {
        given(repository.findBySku("NOPE")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.findBySku("NOPE"))
            .isInstanceOf(ProductNotFoundException.class)
            .hasMessage("El producto NOPE no existe");
    }

    @Test
    void restockPropagaNotFoundSinConsultarElProducto() {
        willThrow(new ProductNotFoundException("NOPE")).given(repository).restock("NOPE", 5);

        assertThatThrownBy(() -> service.restock("NOPE", 5))
                .isInstanceOf(ProductNotFoundException.class);
        verify(repository, never()).findBySku("NOPE");
    }

    @Test
    void restockDevuelveElProductoActualizado() {
        given(repository.findBySku("KB-001")).willReturn(Optional.of(teclado()));

        Product result = service.restock("KB-001", 5);

        assertThat(result.sku()).isEqualTo("KB-001");
        verify(repository).restock("KB-001", 5);
    }

    private static Product teclado() {
        return new Product(
            "KB-001",
            "Teclado mecánico",
            "Switches rojos",
            "Periféricos",
            new BigDecimal("1299.00"),
            50,
            0
        );
    }
}
