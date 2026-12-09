# Technical Design Document (TDD) · MiniTienda

## Qué es un TDD y en qué se diferencia de un ADR

| Documento | Responde | Ejemplo |
|---|---|---|
| **Requerimiento** | ¿Qué necesita el negocio? | "No sobrevender nunca" |
| **ADR** | ¿Qué decidimos y por qué? (una decisión por documento) | "Usaremos Kafka y no RabbitMQ porque…" |
| **TDD** | ¿Cómo queda el sistema completo? (el plano) | Tablas, columnas, tópicos, payloads, endpoints, secuencias, manejo de errores |

El TDD es el **plano de construcción**: con él, dos equipos pueden trabajar en paralelo (uno en
inventario, otro en el frontend) porque los contratos están fijados de antemano. Se escribe
**antes** de programar y se mantiene **al día** después.

## Contenido

| # | Sección | Qué define |
|---|---|---|
| 1 | [Arquitectura](01-arquitectura.md) | Componentes, responsabilidades, comunicación, despliegue local |
| 2 | [Modelo de datos](02-modelo-de-datos.md) | Esquemas `ORDERS` e `INVENTORY`: tablas, restricciones, paquetes |
| 3 | [Contratos de eventos](03-contratos-de-eventos.md) | Tópicos, claves, payloads JSON, garantías |
| 4 | [API REST](04-api-rest.md) | Endpoints internos de cada servicio |
| 5 | [API GraphQL](05-api-graphql.md) | El esquema público para el frontend |
| 6 | [Flujos](06-flujos.md) | Diagramas de secuencia de los casos principales y de error |
| 7 | [Errores y resiliencia](07-errores-y-resiliencia.md) | Cómo viaja un error de Oracle hasta la pantalla; reintentos; DLT; carreras |
| 8 | [Pruebas y observabilidad](08-pruebas-y-observabilidad.md) | Estrategia de pruebas, logs, health, métricas |

## Trazabilidad requerimiento → diseño

| Historia | Dónde se resuelve |
|---|---|
| HU-01 Catálogo | `v_catalog` (vista) → `GET /api/products` → `Query.products` + `Product.stockStatus` |
| HU-02 Carrito | Solo frontend: `cartReducer` + `localStorage` |
| HU-03 Pedido | `POST /api/orders` → `PKG_ORDERS.CREATE_ORDER` → outbox → `Mutation.placeOrder` |
| HU-04 Sin sobreventa | `PKG_INVENTORY.RESERVE_STOCK` (`FOR UPDATE`, todo o nada, idempotente) + `CHECK (available >= 0)` |
| HU-05 Tiempo real | `shop.orders.status-changed` → `Subscription.orderStatusChanged` → `useSubscription` |
| HU-06 Mis pedidos | JPA `findByCustomerEmail...` + `@BatchMapping` para `product` |
| HU-07 Correos | notification-service: 2 listeners, idempotencia por `eventId`, reintentos exponenciales, DLT |
| HU-08 Reabastecer | `PKG_INVENTORY.RESTOCK` → `Mutation.restock` → caché normalizada de Apollo |
| HU-09 Ventas | `PKG_ORDERS.DAILY_SALES` (SYS_REFCURSOR) → `Query.dailySales` |
| HU-10 Actividad en vivo | `Subscription.orderStatusChanged` sin argumento |

---

➡️ [1 · Arquitectura](01-arquitectura.md)
