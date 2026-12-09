# TDD 3 · Contratos de eventos

Este documento es la **fuente de verdad** de los mensajes que viajan por Kafka. Cada servicio tiene
su propia copia en Java (un `record`), y esas copias deben respetar lo que dice aquí.

## 3.1 Convenciones generales

| Aspecto | Convención |
|---|---|
| Formato del valor | JSON UTF-8, como texto (`StringSerializer`) |
| Clave del mensaje | Id del pedido como texto (`"42"`). Garantiza orden por pedido |
| Nombres de campos | `camelCase` |
| Fechas | ISO-8601 en UTC: `2026-12-08T05:56:17.845Z` |
| Dinero | Número JSON (en Java, `BigDecimal`) |
| `eventId` | Identificador único del evento (para trazas e idempotencia) |
| Cabecera `eventType` | Solo en eventos publicados por el outbox (`OrderCreated`, `OrderStatusChanged`) |
| Compatibilidad | Agregar campos es seguro (los consumidores ignoran lo desconocido). Quitar o renombrar campos **rompe** el contrato: requiere tópico nuevo o versión (`shop.orders.created.v2`) |

## 3.2 Tópicos

| Tópico | Particiones | Retención | Clave | Productor | Grupos consumidores |
|---|---|---|---|---|---|
| `shop.orders.created` | 3 | 7 días | orderId | order-service (outbox) | `inventory-service`, `notification-service` |
| `shop.inventory.results` | 3 | 7 días | orderId | inventory-service | `order-service` |
| `shop.orders.status-changed` | 3 | 7 días | orderId | order-service (outbox) | `notification-service`, `graphql-gateway-<uuid>` |
| `<tópico>-dlt` (x3) | 3 | por defecto | la original | `DeadLetterPublishingRecoverer` | (revisión manual) |

## 3.3 `OrderCreated` → `shop.orders.created`

Se publica cuando se crea un pedido. Lo construye `PKG_ORDERS` con `JSON_OBJECT`.

```json
{
  "eventId": "6219f0c8922c08bfe063026ba8c0040f",
  "eventType": "OrderCreated",
  "occurredAt": "2026-12-08T05:51:58.677Z",
  "orderId": 1,
  "customerEmail": "ana@test.com",
  "total": 3247.5,
  "items": [
    { "sku": "KB-001", "quantity": 2, "unitPrice": 1299 },
    { "sku": "MS-001", "quantity": 1, "unitPrice": 649.5 }
  ]
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| eventId | string | sí | Único por evento |
| eventType | string | sí | Siempre `OrderCreated` |
| occurredAt | string ISO-8601 | sí | Momento en que se generó |
| orderId | number | sí | Id del pedido |
| customerEmail | string | sí | Email normalizado (minúsculas) |
| total | number | sí | Total del pedido |
| items[] | array | sí, ≥ 1 | Líneas, ordenadas por sku |
| items[].sku | string | sí | Código del producto |
| items[].quantity | number | sí | Unidades (> 0) |
| items[].unitPrice | number | sí | Precio unitario pagado |

**Quién usa qué**: inventory-service usa `orderId` e `items`; notification-service usa `eventId`,
`orderId`, `customerEmail` y `total`.

## 3.4 `InventoryResult` → `shop.inventory.results`

Lo publica inventory-service tras intentar reservar. Se serializa desde un `record` Java con Jackson.

```json
{
  "eventId": "e6f5c75c-f6d0-4ac8-b4d7-dc063470df68",
  "occurredAt": "2026-12-08T05:48:51.024196838Z",
  "orderId": 22,
  "status": "REJECTED",
  "reason": "Stock insuficiente para LTD-001: pedidos 1, disponibles 0"
}
```

| Campo | Tipo | Descripción |
|---|---|---|
| status | `RESERVED` \| `REJECTED` | Resultado |
| reason | string \| null | Motivo del rechazo; `null` si se reservó |

⚠️ Si el evento de pedido llega repetido, se **vuelve a publicar el mismo resultado** (con otro
`eventId`). order-service lo tolera porque `CHANGE_STATUS` es idempotente.

## 3.5 `OrderStatusChanged` → `shop.orders.status-changed`

Se publica cuando el pedido cambia de estado (solo si realmente cambió).

```json
{
  "eventId": "6219f0c8922d08bfe063026ba8c0040f",
  "eventType": "OrderStatusChanged",
  "occurredAt": "2026-12-08T05:51:58.784Z",
  "orderId": 1,
  "customerEmail": "ana@test.com",
  "previousStatus": "PENDING",
  "status": "CONFIRMED",
  "reason": null,
  "total": 3247.5
}
```

## 3.6 Mensajes en la DLT

Un mensaje en `<tópico>-dlt` conserva **clave y valor originales** y agrega cabeceras:

| Cabecera | Contenido |
|---|---|
| `kafka_dlt-exception-fqcn` | Clase de la excepción |
| `kafka_dlt-exception-cause-fqcn` | Clase de la causa |
| `kafka_dlt-exception-message` | Mensaje |
| `kafka_dlt-exception-stacktrace` | Stack trace completo |
| `kafka_dlt-original-topic` / `-partition` / `-offset` / `-timestamp` | Dónde estaba el original |

## 3.7 Garantías de entrega

| Tramo | Garantía | Cómo |
|---|---|---|
| Base → Kafka (outbox) | Al menos una vez | El relay marca `published_at` **después** del ack |
| Productor → broker | Sin duplicados por reintento de red | `enable.idempotence=true` (por defecto en Kafka 3+) y `acks=all` |
| Broker → consumidor | Al menos una vez | Commit del offset **después** de procesar (`ack-mode: record`) |
| Efecto en el consumidor | Exactamente una vez **en efecto** | Idempotencia de cada consumidor ([ADR-005](../02-adr/ADR-005-idempotencia-y-dlt.md)) |
| Orden | Por pedido | Misma clave → misma partición |

---

⬅️ [2 · Modelo de datos](02-modelo-de-datos.md) · ➡️ [4 · API REST](04-api-rest.md)
