# Kafka 4 · El consumidor con `@KafkaListener`

## Configuración

```yaml
spring:
  kafka:
    consumer:
      group-id: notification-service
      auto-offset-reset: earliest
    listener:
      ack-mode: record
      concurrency: 3
```

| Propiedad | Por qué |
|---|---|
| `group-id` | Identidad del grupo. Mismo valor en varias instancias = se reparten el trabajo |
| `auto-offset-reset: earliest` | Un grupo nuevo empieza desde el principio: no se pierden los eventos publicados antes de arrancar |
| `ack-mode: record` | Confirma el offset **tras cada mensaje** procesado con éxito. Si falla, no se confirma |
| `concurrency: 3` | 3 hilos consumidores por cada `@KafkaListener` (uno por partición) |

### Modos de ack

| Modo | Confirma | Comentario |
|---|---|---|
| `BATCH` (por defecto) | Después de procesar todo el lote de un `poll()` | Más rápido; si falla a la mitad, se reprocesa más |
| `RECORD` ✅ | Después de cada mensaje | Más claro para aprender; reprocesa lo mínimo |
| `MANUAL` / `MANUAL_IMMEDIATE` | Cuando llamas a `ack.acknowledge()` | Control total |

En todos, el commit ocurre **después** de que tu método termina sin excepción → **al menos una vez**.

## Paso 1 · El conversor JSON → objeto

```java
@Bean
RecordMessageConverter kafkaMessageConverter(JsonMapper jsonMapper) {
    return new StringJacksonJsonMessageConverter(jsonMapper);
}
```

El mensaje llega como `String`. Este conversor lo transforma al **tipo del parámetro** del método
anotado. Spring Boot lo detecta como bean y lo conecta a la fábrica de listeners automáticamente.

(`StringJacksonJsonMessageConverter` es la versión para **Jackson 3**, que trae Spring Boot 4. La
de Jackson 2 se llamaba `StringJsonMessageConverter`.)

## Paso 2 · El listener

```java
@Component
public class OrderCreatedListener {

    @KafkaListener(topics = "${app.topics.orders-created}", groupId = "inventory-service")
    public void onOrderCreated(OrderCreatedEvent event,                               // ← JSON convertido
                               @Header(KafkaHeaders.RECEIVED_PARTITION) int partition, // ← metadatos
                               @Header(KafkaHeaders.OFFSET) long offset) {
        log.info("Pedido {} recibido (partición {}, offset {})", event.orderId(), partition, offset);

        ReservationResult result = reservations.reserve(event);   // @Transactional → COMMIT en Oracle
        if (result.replayed()) {
            log.warn("Pedido {} ya estaba procesado: se reenvía el resultado {}", event.orderId(), result.status());
        }
        publisher.publishResult(event.orderId(), result);          // espera el ack de Kafka
    }                                                              // ← sin excepción: commit del offset
}
```

```java
public record OrderCreatedEvent(String eventId, Instant occurredAt, long orderId,
                                String customerEmail, BigDecimal total, List<Item> items) {
    public record Item(String sku, int quantity, BigDecimal unitPrice) { }
}
```

El record es la **copia local del contrato**: inventory-service no depende de ninguna librería de
order-service. Si el JSON trae un campo que el record no declara (por ejemplo `eventType`), se
ignora: Jackson 3 no falla con propiedades desconocidas por defecto. Así el productor puede
**agregar campos** sin romper a nadie, y cada consumidor puede declarar solo lo que usa (el
`ProductInfo` de order-service hace eso con el catálogo).

| Parámetros posibles | Ejemplo |
|---|---|
| El valor convertido | `OrderCreatedEvent event` |
| Una cabecera | `@Header(KafkaHeaders.RECEIVED_KEY) String key`, `@Header("eventType") String type` |
| El registro completo | `ConsumerRecord<String, String> record` |
| Acknowledgment (modo manual) | `Acknowledgment ack` |

### El orden de los pasos importa

```mermaid
flowchart LR
    A[Mensaje] --> B["reserve()<br/>COMMIT en Oracle"] --> C["publishResult()<br/>ack de Kafka"] --> D[commit del offset]
    B -. "💥 caída aquí" .-> R["Se relee el mensaje →<br/>RESERVE_STOCK idempotente<br/>devuelve lo mismo → se publica"]
```

Cualquier caída deja el sistema en un estado del que el **reintento** se recupera. Eso es diseñar
para "al menos una vez".

## Paso 3 · Un servicio, dos tópicos (notification-service)

```java
@KafkaListener(topics = "${app.topics.orders-created}")
public void onOrderCreated(OrderEvents.OrderCreated event, @Header(KafkaHeaders.RECEIVED_PARTITION) int partition) { ... }

@KafkaListener(topics = "${app.topics.order-status-changed}")
public void onStatusChanged(OrderEvents.OrderStatusChanged event, @Header(KafkaHeaders.RECEIVED_PARTITION) int partition) {
    switch (event.status()) {
        case "CONFIRMED" -> send(..., "¡Tu pedido #" + event.orderId() + " está confirmado!", ...);
        case "REJECTED"  -> send(..., "No pudimos completar tu pedido #" + event.orderId(), "Motivo: " + event.reason() + ...);
        default -> log.debug("Estado {} sin notificación", event.status());
    }
}
```

Sin `groupId` en la anotación, se usa `spring.kafka.consumer.group-id`.

### Concurrencia en acción

Con `concurrency: 3` y `logging.level.com.minitienda: DEBUG`:

```text
[hilo org.springframework.kafka.KafkaListenerEndpointContainer#0-0-C-1 | partición 0] OrderCreated 12
[hilo org.springframework.kafka.KafkaListenerEndpointContainer#0-2-C-1 | partición 2] OrderCreated 13
```

Distintos hilos, distintas particiones, en paralelo. ⚠️ Por eso el código del listener debe ser
**seguro para hilos**: `NotificationStore` usa `ConcurrentLinkedDeque` y un `Set` concurrente.

## Paso 4 · Consumidor sin grupo fijo (gateway)

```java
@KafkaListener(topics = "${app.topics.order-status-changed}", groupId = "graphql-gateway-${random.uuid}")
public void onStatusChanged(OrderStatusChangedEvent event) {
    sink.tryEmitNext(event);
}
```

Cada **instancia** del gateway necesita **todos** los eventos (para avisar a los navegadores
conectados **a ella**). Si compartieran grupo, se repartirían los eventos y un navegador se
perdería la mitad. `${random.uuid}` da a cada instancia su propio grupo, y
`auto-offset-reset: latest` hace que solo reciba lo nuevo. Ver [GraphQL 6](../05-graphql/06-suscripciones.md).

## 🧪 Compruébalo

1. Arranca una **segunda instancia** de inventario desde tu Mac (la primera sigue en Docker):

   ```bash
   cd inventory-service
   SERVER_PORT=9082 ./mvnw spring-boot:run
   ```

   Como comparten `groupId`, Kafka rebalancea: en los logs de cada instancia verás
   `partitions assigned` con **menos** particiones (por ejemplo 2 y 1). Crea varios pedidos y
   observa que cada uno lo procesa **una sola** instancia. Detén la del IDE (Ctrl+C) y la de Docker
   vuelve a recibir las 3.

2. Cambia `concurrency: 3` por `5` en notification-service: dos hilos quedarán sin partición
   (`partitions assigned: []`).

## Para recordar

- 💡 `@KafkaListener(topics, groupId)` + un `RecordMessageConverter` = JSON a record.
- 💡 El offset se confirma **después** de que el método termine sin excepción.
- 💡 Records del consumidor con **solo** los campos que usa.
- 💡 `concurrency` ≤ particiones; código seguro para hilos.

---

⬅️ [El productor](03-productor.md) · ➡️ [Errores, reintentos y DLT](05-errores-reintentos-dlt.md)
