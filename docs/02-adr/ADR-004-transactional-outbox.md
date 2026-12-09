# ADR-004 · Patrón Transactional Outbox para publicar eventos

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

Al crear un pedido hay que hacer **dos escrituras en dos sistemas distintos**: guardar el pedido
en Oracle y publicar `OrderCreated` en Kafka. No existe una transacción que abarque ambos. Si se
hacen por separado, cualquier orden falla en algún escenario:

| Orden | Qué pasa si falla en medio |
|---|---|
| 1) COMMIT en Oracle, 2) publicar en Kafka | Kafka caído o el proceso muere → **pedido sin evento**: queda PENDING para siempre (viola RNF-03) |
| 1) publicar en Kafka, 2) COMMIT en Oracle | El COMMIT falla → **evento sin pedido**: inventario reserva stock de un pedido que no existe |

A esto se le llama **el problema de la doble escritura** (*dual write*).

## Decisión

Usaremos el patrón **Transactional Outbox**:

1. Una tabla `OUTBOX` en el esquema `ORDERS` (`id`, `aggregate_id`, `event_type`, `topic`,
   `payload` JSON, `created_at`, `published_at`).
2. `PKG_ORDERS.CREATE_ORDER` y `CHANGE_STATUS` insertan el evento en `OUTBOX` **dentro de la misma
   transacción** que el cambio de negocio. O se guardan ambos, o ninguno.
3. Un **relay** (`OutboxPublisher`, un `@Scheduled` cada 500 ms) lee las filas con
   `published_at IS NULL` en orden de `id`, las envía a Kafka **esperando la confirmación** y marca
   `published_at`.
4. Si el envío falla, el relay se detiene en ese mensaje y lo reintenta en la siguiente vuelta
   (conserva el orden).
5. El JSON del evento se construye **en PL/SQL** con `JSON_OBJECT`/`JSON_ARRAYAGG`.

```mermaid
sequenceDiagram
    participant J as order-service
    participant DB as Oracle (ORDERS)
    participant R as OutboxPublisher
    participant K as Kafka
    J->>DB: CREATE_ORDER (INSERT orders, order_items, outbox)
    DB-->>J: COMMIT ✔ (todo o nada)
    loop cada 500 ms
        R->>DB: SELECT ... FROM outbox WHERE published_at IS NULL
        R->>K: send(topic, key=orderId, payload) y espera ack
        K-->>R: ack
        R->>DB: UPDATE outbox SET published_at = SYSTIMESTAMP
    end
```

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Publicar después del COMMIT y "esperar que no falle"** | Es lo que hace la mayoría de los tutoriales. Pierde eventos en producción. |
| **Transacciones de Kafka (`KafkaTransactionManager`) sincronizadas con la base** | Sincronizan, pero no son una transacción distribuida real (XA): sigue habiendo una ventana entre ambos commits. |
| **Change Data Capture con Debezium** | Lee el log de la base y publica cambios. Es lo más robusto para alto volumen, pero requiere Kafka Connect y configuración de Oracle (LogMiner). Demasiado para este curso. |
| **Oracle Advanced Queuing / Transactional Event Queues** | Oracle 23ai puede publicar a "colas Kafka" dentro de la propia base. Muy interesante, pero ata el diseño a Oracle y no enseña el patrón general. |

## Consecuencias

**Positivas**
- Atomicidad real entre el cambio de negocio y su evento (RNF-02, RNF-03).
- Si Kafka está caído, los pedidos se siguen creando; los eventos se publican cuando vuelva.
- La tabla `OUTBOX` es también un registro auditable de todo lo que se publicó.

**Negativas**
- **Al menos una vez**: si el proceso muere entre el `send` y el `UPDATE`, el evento se reenviará →
  consumidores idempotentes ([ADR-005](ADR-005-idempotencia-y-dlt.md)).
- **Latencia extra** de hasta 500 ms (el intervalo de sondeo).
- **Una sola instancia**: con varias instancias de order-service, dos relays podrían enviar la misma
  fila. Solución documentada (no implementada): `SELECT ... FOR UPDATE SKIP LOCKED` para que cada
  instancia tome filas distintas, o elegir un líder. Ver [ejercicio 4](../05-practica/02-ejercicios.md).
- La tabla crece: en producción se purgan las filas publicadas antiguas (job nocturno).

---

⬅️ [ADR-003](ADR-003-kafka-como-bus-de-eventos.md) · ➡️ [ADR-005](ADR-005-idempotencia-y-dlt.md)
