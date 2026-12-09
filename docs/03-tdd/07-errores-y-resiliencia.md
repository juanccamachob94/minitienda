# TDD 7 · Errores y resiliencia

## 7.1 El viaje de un error, de Oracle a la pantalla

Ejemplo: el pedido repite un SKU.

```mermaid
flowchart TB
    A["PL/SQL<br/>RAISE_APPLICATION_ERROR(-20001, 'El pedido repite un SKU')"]
    B["JDBC<br/>SQLException errorCode=20001<br/>'ORA-20001: El pedido repite un SKU\nORA-06512: at ...'"]
    C["Spring JDBC<br/>UncategorizedSQLException (DataAccessException)"]
    D["OrderProcedures.translate()<br/>→ InvalidOrderException('El pedido repite un SKU')"]
    E["ApiExceptionHandler<br/>→ HTTP 400 ProblemDetail {detail: ...}"]
    F["Gateway RestClient defaultStatusHandler<br/>→ RemoteServiceException(400, detail)"]
    G["GraphQlErrorResolver<br/>→ error GraphQL classification BAD_REQUEST"]
    H["Apollo: CombinedGraphQLErrors<br/>→ errorMessage() → ⚠️ en pantalla"]
    A --> B --> C --> D --> E --> F --> G --> H
```

Cada capa **traduce** el error a su propio idioma, sin filtrar detalles internos de la anterior:
la pantalla nunca ve "ORA-20001" ni un stack trace.

## 7.2 Catálogo de errores

| Situación | Dónde se detecta | Resultado para el usuario |
|---|---|---|
| Email mal formado, cantidad 0, lista vacía | Bean Validation (`@Valid`) en order-service | `"items[0].quantity: debe ser mayor que 0"` |
| SKU inexistente | `OrderService` (consulta precios) | `"Productos inexistentes: XYZ"` |
| SKU repetido | `PKG_ORDERS` (`DUP_VAL_ON_INDEX` → -20001) | `"El pedido repite un SKU"` |
| Stock insuficiente | `PKG_INVENTORY` | No es error: pedido **REJECTED** con motivo |
| inventory-service caído al crear | `InventoryClient` | HTTP 503 → `"No se pudo consultar el inventario"` |
| Kafka caído | `OutboxPublisher` | Nada visible: el pedido queda PENDING hasta que Kafka vuelva |
| Base caída durante un evento | Listener (excepción) | Reintentos; si persiste, DLT |
| JSON inválido en un tópico | Conversor (`ConversionException`) | Directo a DLT (no reintentable) |
| Pedido inexistente en un resultado | `ORA-20002` → `OrderNotFoundException` | Directo a DLT (no reintentable) |
| Correo rebota | `EmailBouncedException` | Reintentos exponenciales; luego DLT |
| Consulta GraphQL mal escrita | graphql-java (validación) | `ValidationError` sin ejecutar nada |
| WebSocket desde un origen no permitido | Spring WebSocket | Handshake 403 |

## 7.3 Política de reintentos por consumidor

| Consumidor | BackOff | Intentos totales | No reintentables |
|---|---|---|---|
| inventory-service | Fijo 1 s | 4 (1 + 3) | Conversión |
| order-service | Fijo 1 s | 4 | Conversión, `OrderNotFoundException`, `InvalidStatusTransitionException` |
| notification-service | Exponencial 1 s → 2 s → 4 s | 4 | Conversión |
| graphql-gateway | El de Spring Kafka por defecto (sin bean propio) | 10, luego solo se registra en el log | — (no hay DLT: perder un aviso en pantalla es tolerable) |

**¿Por qué reintentar en el mismo hilo y no en otro tópico?** Porque bloquear la partición
mientras se reintenta **conserva el orden** de los eventos de un pedido. El costo: los pedidos
detrás esperan unos segundos.

## 7.4 Consistencia eventual: qué ve el usuario y cuándo

| Momento | Base ORDERS | Base INVENTORY | Pantalla |
|---|---|---|---|
| t = 0 | Pedido PENDING + outbox | sin cambios | "Pendiente" |
| t ≈ 0.5 s | outbox publicado | reserva + descuento | "Pendiente" |
| t ≈ 0.6 s | CONFIRMED + outbox | — | "Pendiente" |
| t ≈ 1.1 s | outbox publicado | — | "Confirmado" (vía WebSocket o consulta) |

Durante ~1 segundo los dos esquemas "no están de acuerdo". Es aceptable porque el estado PENDING
lo comunica honestamente al usuario. Lo que **nunca** pasa es que queden en desacuerdo para siempre.

## 7.5 Condiciones de carrera identificadas

| Carrera | Mitigación |
|---|---|
| Dos pedidos por la última unidad | `SELECT ... FOR UPDATE` |
| Deadlock entre pedidos multiproducto | Bloquear siempre en orden de SKU |
| El mismo pedido procesado por dos consumidores (rebalanceo) | PK de `reservations` + `DUP_VAL_ON_INDEX` |
| Dos cambios de estado simultáneos del mismo pedido | `SELECT ... FOR UPDATE` en `CHANGE_STATUS` |
| El evento llega antes de que el navegador se suscriba | `cache-and-network` + polling mientras esté PENDING |
| Dos relays del outbox (varias instancias) | **No mitigado** (una instancia). Ver [ejercicio 4](../05-practica/02-ejercicios.md) |

## 7.6 Qué NO cubre este diseño (y cómo se haría)

| Tema | Enfoque profesional |
|---|---|
| Servicio que responde lento | *Timeouts* en `RestClient` + *circuit breaker* (Resilience4j) |
| Liberar stock si el pedido se cancela | Saga con evento de compensación (`OrderCancelled` → `RELEASE_STOCK`). [Ejercicio 2](../05-practica/02-ejercicios.md) |
| Reprocesar la DLT | Herramienta o endpoint que relea `*-dlt` y republique en el tópico original tras corregir |
| Alertas | Métrica de mensajes en DLT y de *lag* del grupo, con alertas |

---

⬅️ [6 · Flujos](06-flujos.md) · ➡️ [8 · Pruebas y observabilidad](08-pruebas-y-observabilidad.md)
