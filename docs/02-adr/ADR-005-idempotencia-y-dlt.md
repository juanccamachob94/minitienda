# ADR-005 · Consumidores idempotentes, reintentos y Dead Letter Topics

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- Kafka y el outbox garantizan entrega **al menos una vez**: un mismo evento puede llegar 2+ veces
  (reenvío del relay, rebalanceo de consumidores, reintento tras un error).
- Algunos errores son **pasajeros** (la base no responde un segundo, el servidor de correo está
  saturado) y otros son **permanentes** (JSON mal formado, un pedido que no existe).
- Un mensaje que falla siempre ("mensaje envenenado") no debe bloquear la partición (RNF-05).

## Decisión

### Idempotencia: cada consumidor, a su manera

| Consumidor | Técnica |
|---|---|
| inventory-service | La tabla `RESERVATIONS` tiene PK `order_id`. `RESERVE_STOCK` busca primero si el pedido ya se procesó y, si es así, devuelve el mismo resultado (`o_replayed = 1`) sin tocar el stock. Si dos hilos compiten, el segundo choca con la PK (`DUP_VAL_ON_INDEX`) y devuelve el resultado del primero. |
| order-service | `CHANGE_STATUS` es idempotente por la **máquina de estados**: si el pedido ya está en el estado pedido, devuelve 0 y no hace nada. |
| notification-service | Recuerda los `eventId` ya procesados (en memoria, en esta versión). |
| graphql-gateway | No necesita: reenviar un cambio de estado a la pantalla es inofensivo. |

### Reintentos y DLT

1. Cada servicio declara un `DefaultErrorHandler` de Spring Kafka:
   - inventory-service y order-service: **3 reintentos** cada 1 s (`FixedBackOff`).
   - notification-service: **3 reintentos** con espera **exponencial** 1 s, 2 s, 4 s (`ExponentialBackOff`),
     porque el fallo típico es un sistema externo saturado.
2. Tras agotar los reintentos, el mensaje se publica en **`<tópico>-dlt`** (Dead Letter Topic) en la
   misma partición, con cabeceras que describen la excepción, y el consumidor sigue con el siguiente.
3. Las excepciones **no reintentables** van directo a la DLT: errores de conversión JSON y, en
   order-service, `OrderNotFoundException` e `InvalidStatusTransitionException`.
4. El offset se confirma **después** de procesar cada mensaje (`ack-mode: record`).

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **"Exactly once" de Kafka** | Solo es exacto dentro de Kafka (leer-procesar-escribir entre tópicos). En cuanto hay una base de datos de por medio, la idempotencia del consumidor sigue siendo necesaria. |
| **Ignorar los errores (log y continuar)** | Pierde mensajes en silencio. |
| **Reintentar para siempre** | Un mensaje envenenado bloquea la partición y todos los pedidos detrás de él. |
| **Retry topics no bloqueantes (`@RetryableTopic`)** | Reintenta en tópicos aparte sin bloquear la partición. Útil con esperas largas, pero **rompe el orden** por clave. Lo mencionamos como alternativa. |
| **Tabla `processed_events` genérica** | Válida y común. Aquí se aprovechan claves de negocio que ya existían (`order_id`), que es más simple y expresivo. |

## Consecuencias

**Positivas**
- Procesar dos veces el mismo evento nunca duplica stock, estados ni correos.
- Los fallos transitorios se resuelven solos; los permanentes quedan aislados en la DLT para revisión.

**Negativas**
- Hay que **monitorear las DLT**: un mensaje en DLT es un pedido que necesita atención humana.
- Mientras se reintenta un mensaje (hasta ~7 s en notificaciones), su partición espera.
- La idempotencia en memoria de notification-service se pierde al reiniciar (aceptable en esta
  versión; en producción iría en una tabla o en Redis).

---

⬅️ [ADR-004](ADR-004-transactional-outbox.md) · ➡️ [ADR-006](ADR-006-graphql-como-bff.md)
