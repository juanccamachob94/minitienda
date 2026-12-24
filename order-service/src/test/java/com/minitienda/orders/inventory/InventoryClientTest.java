package com.minitienda.orders.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.minitienda.orders.config.HttpClientsConfig;
import com.minitienda.orders.config.AppProperties;

import org.springframework.test.web.client.MockRestServiceServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;

import java.math.BigDecimal;
import java.util.List;

@RestClientTest(
    components = InventoryClient.class,
    properties = "app.inventory-url=http://inventory.test"
)
@Import(HttpClientsConfig.class)
@EnableConfigurationProperties(AppProperties.class)
public class InventoryClientTest {
    @Autowired
    InventoryClient client;

    @Autowired
    MockRestServiceServer server;

    @Test
    void pideLosSkuComoQueryParamsYLeeSoloLoQueNecesita() {
        String testUrl = "http://inventory.test/api/products?sku=KB-001&sku=MS-001";
        String respond = """
            [{"sku":"KB-001","name":"Teclado","price":1299,"available":50},
             {"sku":"MS-001","name":"Mouse","price":649,"available":80}]
        """;

        server.expect(requestTo(testUrl)).andRespond(withSuccess(respond, MediaType.APPLICATION_JSON));

        List<ProductInfo> products = client.findBySkus(List.of("KB-001", "MS-001"));

        assertThat(products).containsExactly(
            new ProductInfo("KB-001", new BigDecimal("1299")),
            new ProductInfo("MS-001", new BigDecimal("649"))
        );
    }

    @Test
    void unErrorDeInventarioSeTraduceAInventoryUnavailable() {
        String testUrl = "http://inventory.test/api/products?sku=KB-001";

        server.expect(requestTo(testUrl)).andRespond(withServerError());

        assertThatThrownBy(() -> client.findBySkus(List.of("KB-001")))
            .isInstanceOf(InventoryUnavailableException.class)
            .hasMessage("No se pudo consultar el inventario");
    }
}
