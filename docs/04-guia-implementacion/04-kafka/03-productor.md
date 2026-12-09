# Kafka 3 · El productor con Spring Kafka

## Configuración

```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    producer:
      acks: all
```

Spring Boot crea un `KafkaTemplate<String, String>` con `StringSerializer` para clave y valor (los
valores por defecto). No hace falta más.

### Propiedades del productor que importan

| Propiedad | Valor | Por qué |
|---|---|---|
| `acks` | `all` | El broker confirma cuando **todas** las réplicas sincronizadas tienen el mensaje. Máxima durabilidad |
| `enable.idempotence` | `true` (por defecto desde Kafka 3) | Si un reintento de red reenvía un lote, el broker lo descarta: sin duplicados **por el productor** |
| `retries` | Muy alto (por defecto) | Reintenta fallos transitorios |
| `linger.ms` / `batch.size` | por defecto | Agrupar mensajes en lotes (rendimiento) |
| `compression.type` | `none` | En producción, `lz4` o `zstd` |

## ¿Por qué String y no un serializador JSON?

```java
String json = jsonMapper.writeValueAsString(event);
kafka.send(topic, key, json);
```

Spring Kafka ofrece serializadores JSON que agregan cabeceras con el **nombre de la clase Java**.
Eso acopla productor y consumidor a la misma clase (y al mismo paquete). Serializando nosotros
mismos:

- A Kafka llegan solo **bytes de un JSON**: el contrato es el JSON ([TDD 3](../../03-tdd/03-contratos-de-eventos.md)).
- Cada servicio tiene **su propio record** con los campos que le interesan.
- order-service ni siquiera serializa: el JSON lo arma Oracle con `JSON_OBJECT`.

## Productor 1 · `InventoryEventPublisher` (envío directo)

```java
public void publishResult(long orderId, ReservationResult result) {
    var event = new InventoryResultEvent(
            UUID.randomUUID().toString(), Instant.now(), orderId, result.status(), result.reason());

    String key = Long.toString(orderId);                 // ← la clave: orden por pedido
    String json = jsonMapper.writeValueAsString(event);

    try {
        SendResult<String, String> sent = kafka.send(topics.inventoryResults(), key, json)
                .get(10, TimeUnit.SECONDS);              // ← esperamos la confirmación
        log.info("Resultado {} del pedido {} publicado en {}-{}@{}", ...);
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrumpido publicando el resultado", e);
    } catch (ExecutionException | TimeoutException e) {
        throw new IllegalStateException("No se pudo publicar el resultado del pedido " + orderId, e);
    }
}
```

### `send()` es asíncrono

`kafka.send(...)` devuelve un `CompletableFuture<SendResult>` **inmediatamente**; el mensaje se
envía en segundo plano. Dos estilos:

| Estilo | Código | Cuándo |
|---|---|---|
| Esperar (`.get(timeout)`) | `kafka.send(...).get(10, SECONDS)` | Cuando **debes** saber si se envió antes de seguir ✅ aquí |
| Callback | `kafka.send(...).whenComplete((r, ex) -> ...)` | Alto volumen donde un fallo puntual se maneja aparte |
| *Fire and forget* | `kafka.send(...)` y nada más | ❌ Si falla, no te enteras |

Aquí esperamos porque estamos **dentro de un listener**: si la publicación falla, la excepción sube,
el offset del mensaje original **no se confirma** y se reintenta todo. Gracias a la idempotencia de
`RESERVE_STOCK`, reintentar es seguro.

⚠️ Captura `InterruptedException` y restaura el flag (`Thread.currentThread().interrupt()`): tragarla
impide que el hilo se detenga correctamente.

## Productor 2 · `OutboxPublisher` (desde la base)

```java
@Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms}")
public void publishPending() {
    List<OutboxMessage> pending = jdbc.sql("""
                    SELECT id, aggregate_id, event_type, topic, payload
                      FROM outbox
                     WHERE published_at IS NULL
                     ORDER BY id
                     FETCH FIRST :limit ROWS ONLY
                    """)
            .param("limit", props.outbox().batchSize())
            .query(OutboxMessage.class)
            .list();

    for (OutboxMessage message : pending) {
        try {
            publish(message);
        } catch (Exception ex) {
            log.warn("No se pudo publicar el evento {} del outbox: {}", message.id(), ex.getMessage());
            return;                                       // ← se detiene: no desordenar
        }
    }
}

private void publish(OutboxMessage message) throws Exception {
    var record = new ProducerRecord<>(message.topic(), Long.toString(message.aggregateId()), message.payload());
    record.headers().add("eventType", message.eventType().getBytes(StandardCharsets.UTF_8));

    var result = kafka.send(record).get(10, TimeUnit.SECONDS);

    jdbc.sql("UPDATE outbox SET published_at = SYSTIMESTAMP WHERE id = :id")
            .param("id", message.id())
            .update();
}
```

| Decisión | Por qué |
|---|---|
| `ProducerRecord` en vez de `send(topic, key, value)` | Para agregar **cabeceras** |
| Cabecera `eventType` | Metadatos fuera del cuerpo: un consumidor podría filtrar o enrutar sin parsear el JSON |
| El tópico viene **de la fila** | `PKG_ORDERS` decide adónde va cada evento; el relay es genérico |
| `ORDER BY id` + parar en el primer fallo | Si el evento 5 falla y publicáramos el 6, el orden por pedido se rompería |
| `UPDATE` **después** del ack | Si el proceso muere entre medias, el evento se reenvía (al menos una vez). Al revés, podría perderse |

Explicación completa del patrón: [Kafka 6](06-garantias-idempotencia-outbox.md) y [ADR-004](../../02-adr/ADR-004-transactional-outbox.md).

## Log de publicación

```text
Outbox 4 -> OrderStatusChanged [shop.orders.status-changed-2@0] pedido 2
            ↑ tipo               ↑ tópico               ↑partición ↑offset
```

## 🧪 Compruébalo

1. `make logs order-service inventory-service`, crea un pedido y sigue las líneas `Outbox` y `Resultado`.
2. Mira que el pedido 7 siempre cae en la misma partición en los tres tópicos (`hash("7") % 3`).
3. Detén Kafka, crea un pedido, observa los `WARN` del outbox y la fila con `published_at` nulo.
   Levanta Kafka y míralo publicarse:

```bash
docker compose stop kafka
# crea un pedido en la tienda
make sql-orders     # SELECT id, event_type, published_at FROM outbox ORDER BY id DESC FETCH FIRST 3 ROWS ONLY;
docker compose start kafka
```

---

⬅️ [La CLI en la práctica](02-cli-en-practica.md) · ➡️ [El consumidor](04-consumidor.md)
