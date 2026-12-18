package com.minitienda.inventory.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.   override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(ProductController.class)
public class ProductControllerTest {
  @Autowired
  MockMvcTester mvc;

  @MockitoBean
  ProductService service;

  @Test
  void listaElCatalogoComoJson() {
    given(service.findAll(null)).willReturn(List.of(teclado()));

    assertThat(mvc.get().uri("/api/products"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$[0].sku").isEqualTo("KB-001");

  }

  @Test
  void pasaLosSkusRepetidosComoLista() {
    given(service.findAll(List.of("KB-001", "MS-001"))).willReturn(List.of(teclado()));

    assertThat(mvc.get().uri("/api/products?sku=KB-001&sku=MS-001"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.length()")
        .isEqualTo(1);
  }

  @Test
  void responde404ConProblemDetailsSiElProductoNoExiste() {
    given(service.findBySku("NOPE")).willThrow(new ProductNotFoundException("NOPE"));

    assertThat(mvc.get().uri("/api/products/NOPE"))
        .hasStatus(HttpStatus.NOT_FOUND)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("El producto NOPE no existe");
  }

  @Test
  void reabasteceYDevuelveElProducto() {
    given(service.restock("KB-001", 5)).willReturn(teclado());

    assertThat(
        mvc.post().uri("/api/products/KB-001/restock")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                    {"quantity": 5}
                """)
    )
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.sku")
        .isEqualTo("KB-001");
  }

  @Test
  void rechazaCantidadNegativaSinLlamarAServicio() {
    assertThat(
        mvc.post().uri("/api/products/KB-001/restock")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"quantity": -1}
                """)
    )
        .hasStatus(HttpStatus.BAD_REQUEST)
        .bodyJson()
        .extractingPath("$.detail").isEqualTo("quantity: debe ser mayor que 0");

    verify(service, never()).restock(anyString(), anyInt());
  }

  @Test
  void rechazaJsonIlegible() {
    assertThat(
        mvc.post().uri("/api/products/KB-001/restock")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"quantity": "x"}
                """)
    )
        .hasStatus(HttpStatus.BAD_REQUEST);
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
