package com.minitienda.orders;

import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.testcontainers.junit.jupiter.Container;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.TestConfiguration;

import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.kafka.KafkaContainer;

import org.springframework.context.annotation.Bean;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.kafka.config.TopicBuilder;

import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;

import com.minitienda.orders.inventory.InventoryClient;
import com.minitienda.orders.inventory.ProductInfo;
import com.minitienda.orders.order.CreateOrderRequest;
import com.minitienda.orders.order.OrderResponse;
import com.minitienda.orders.order.OrderService;
import com.minitienda.orders.order.OrderStatus;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.Consumer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

import tools.jackson.databind.JsonNode;

@SpringBootTest
@Testcontainers
class OrderFlowIT {
    private static final String ORDERS_CREATED = "shop.orders.created";
    private static final String STATUS_CHANGED = "shop.orders.status-changed";
    private static final String INVENTORY_RESULTS = "shop.inventory.results";

    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @TestConfiguration
    static class Topics {
        @Bean
        NewTopic ordersCreated() {
            return TopicBuilder.name(ORDERS_CREATED).partitions(3).build();
        }

        @Bean
        NewTopic statusChanged() {
            return TopicBuilder.name(STATUS_CHANGED).partitions(3).build();
        }

        @Bean
        NewTopic inventoryResults() {
            return TopicBuilder.name(INVENTORY_RESULTS).partitions(3).build();
        }

        @Bean
        NewTopic inventoryResultsDlt() {
            return TopicBuilder.name(INVENTORY_RESULTS + "-dlt").partitions(3).build();
        }
    }

    // inventory-service no existe en este test: respondemos sus precios con un mock
    @MockitoBean
    InventoryClient inventory;

    @Autowired
    OrderService orderService;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    ConsumerFactory<String, String> consumerFactory;

    @Autowired
    JsonMapper jsonMapper;

    @Test
    void elPedidoSePublicaYSeConfirmaConElResultadoDeInventario() throws Exception {
        when(inventory.findBySkus(anyCollection()))
            .thenReturn(List.of(new ProductInfo("KB-001", new BigDecimal("1299"))));

        // 1. Crear el pedido: queda PENDING y el outbox publica OrderCreated
        OrderResponse order = orderService.create(
            new CreateOrderRequest(
                "Ana@Test.com",
                List.of(new CreateOrderRequest.Item("KB-001", 2))
            )
        );
        String key = Long.toString(order.id());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.total()).isEqualByComparingTo("2598");

        ConsumerRecord<String, String> created = awaitRecord(ORDERS_CREATED, key);

        JsonNode createdJson = jsonMapper.readTree(created.value());

        assertThat(header(created, "eventType")).isEqualTo("OrderCreated");
        assertThat(createdJson.propertyNames())
            .containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId", "customerEmail", "total", "items");
        assertThat(createdJson.get("customerEmail").asString()).isEqualTo("ana@test.com");
        assertThat(createdJson.get("items").get(0).get("unitPrice").asInt()).isEqualTo(1299);

        // Inventario responde RESERVED: el pedido pasa a CONFIRMED y se publica OrderStatusChanged

        String kafkaMessage = """
            {"eventId":"r-1","occurredAt":"2026-12-23T08:00:00Z","orderId":%s,"status":"RESERVED","reason":null}
        """;

        kafkaTemplate.send(INVENTORY_RESULTS, key, kafkaMessage.formatted(key)).get();

        JsonNode changed = jsonMapper.readTree(awaitRecord(STATUS_CHANGED, key).value());
        assertThat(changed.get("previousStatus").asString()).isEqualTo("PENDING");
        assertThat(changed.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(orderService.findById(order.id()).status()).isEqualTo(OrderStatus.CONFIRMED);
    }

    private ConsumerRecord<String, String> awaitRecord(String topic, String key) {
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("it-" + topic + "-" + key, null)) {
            consumer.subscribe(List.of(topic));

            long deadline = System.currentTimeMillis() + 30_000;

            while(System.currentTimeMillis() < deadline)
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500)))
                    if (key.equals(record.key()))
                        return record;
        }

        throw new AssertionError("No llegó ningún mensaje con clave " + key + " a " + topic + " en 30 s");
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
