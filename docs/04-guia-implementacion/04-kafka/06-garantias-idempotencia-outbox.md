# Kafka 6 · Garantías de punta a punta: outbox e idempotencia

Este capítulo une todo: por qué MiniTienda **no pierde eventos** y **no los aplica dos veces**.

## Problema 1 · La escritura doble (*dual write*)

Crear un pedido implica dos escrituras en dos sistemas distintos: Oracle y Kafka. No existe una
transacción que abarque ambos.

```java
// ❌ Versión ingenua
@Transactional
public long createOrder(...) {
    long id = insertarPedido(...);
    kafka.send("shop.orders.created", ...);   // ¿y si la transacción hace rollback después? evento fantasma
    return id;
}                                             // ¿y si el COMMIT va bien pero Kafka estaba caído? evento perdido
```

| Orden | Fallo posible |
|---|---|
| Kafka primero, luego COMMIT | Se publica, pero el COMMIT falla → **evento de un pedido que no existe** |
| COMMIT primero, luego Kafka | El COMMIT va bien, Kafka falla (o el proceso muere) → **pedido sin evento**, nunca se reserva stock |

## Solución · Transactional Outbox

```mermaid
flowchart LR
    subgraph TX["UNA transacción Oracle"]
        A[INSERT orders] --> B[INSERT order_items] --> C["INSERT outbox<br/>(published_at NULL)"]
    end
    TX -->|COMMIT| D[(outbox)]
    D -->|"cada 500 ms"| E[OutboxPublisher]
    E -->|"send + ack"| K[Kafka]
    E -->|"UPDATE published_at"| D
```

1. El evento se guarda como **una fila más**, en la **misma transacción** que el pedido.
   Atomicidad de la base: o están los dos, o ninguno.
2. Un proceso aparte (el *relay*) publica lo pendiente y lo marca.

### Qué garantiza

| Escenario | Resultado |
|---|---|
| Falla `CREATE_ORDER` | Rollback: ni pedido ni evento ✅ |
| Kafka caído | Los eventos esperan en la tabla y salen al volver ✅ |
| El relay muere **tras** enviar y **antes** del UPDATE | El evento se **reenvía** al reiniciar → duplicado ⚠️ |

El último caso es inevitable: el outbox da **al menos una vez**. De ahí el problema 2.

### Variantes que conviene conocer

| Variante | Cómo |
|---|---|
| **Polling** (la nuestra) | `SELECT ... WHERE published_at IS NULL` periódico. Simple |
| **CDC** (*Change Data Capture*) | Debezium lee el *redo log* de Oracle y publica los INSERT del outbox. Sin polling, menor latencia, más infraestructura |
| Varias instancias | `SELECT ... FOR UPDATE SKIP LOCKED` para repartir filas sin publicar dos veces ([ejercicio 4](../../05-practica/02-ejercicios.md)) |
| Limpieza | Borrar periódicamente filas publicadas hace más de N días |

## Problema 2 · Duplicados: consumidores idempotentes

**Idempotente**: procesar el mismo mensaje dos veces produce el mismo efecto que una.

Fuentes de duplicados en este sistema: el relay del outbox, los reintentos del `DefaultErrorHandler`,
los rebalanceos y una caída entre procesar y confirmar el offset.

### Las tres técnicas del proyecto

| Consumidor | Técnica | Implementación |
|---|---|---|
| inventory-service | **Registro de procesados con clave natural** | PK de `reservations` = `order_id`. Si existe, devolver el resultado guardado (`o_replayed = 1`). Si dos llegan a la vez, `DUP_VAL_ON_INDEX` lo detecta |
| order-service | **Máquina de estados** | `CHANGE_STATUS` a un estado en el que ya está → devuelve 0 y no hace nada. Transición imposible → error no reintentable |
| notification-service | **Registro de `eventId` procesados** | `Set` concurrente en memoria (en producción: tabla con PK o Redis con expiración) |

### Por qué en inventario el registro va **en la misma transacción**

```sql
-- dentro de RESERVE_STOCK, en una única transacción:
UPDATE stock ...                              -- efecto
INSERT INTO reservations (order_id, ...)      -- marca de "procesado"
```

Si el registro de procesados estuviera en otro sistema (Redis) y el efecto en Oracle, volveríamos
a tener una escritura doble. **Efecto y marca, juntos.**

## La cadena completa de garantías

```mermaid
flowchart LR
    A["Pedido + evento<br/>(misma transacción)"] -->|"outbox:<br/>al menos 1 vez"| B[Kafka]
    B -->|"acks=all +<br/>idempotent producer"| B
    B -->|"commit tras procesar:<br/>al menos 1 vez"| C[Consumidor]
    C -->|"idempotencia"| D["Efecto aplicado<br/>EXACTAMENTE una vez"]
```

## ¿Y las transacciones de Kafka (*exactly-once semantics*)?

Kafka ofrece transacciones que hacen atómico "consumir de A + producir en B + confirmar offset".
Funcionan **solo dentro de Kafka**: no incluyen la base de datos. Como cada consumidor de
MiniTienda escribe en Oracle, la idempotencia es la herramienta correcta. Las transacciones de
Kafka brillan en procesamiento de flujos puro (Kafka Streams).

## 🧪 Compruébalo: fuerza un duplicado

```bash
cd docker-dev
make sql-orders
```

```sql
-- Marca como "no publicado" el último OrderCreated: el relay lo reenviará
UPDATE outbox SET published_at = NULL
 WHERE id = (SELECT MAX(id) FROM outbox WHERE event_type = 'OrderCreated');
COMMIT;
```

En `make logs inventory-service order-service` verás:

```text
inventory-service | Pedido 25 ya estaba procesado: se reenvía el resultado RESERVED
order-service     | Pedido 25 ya estaba en CONFIRMED: evento duplicado ignorado
```

Y en `make sql-inventory`, el stock **no** se descontó dos veces (`stock_movements` tiene un solo
movimiento para ese pedido). notification-service tampoco envía otro correo: el `eventId` del
evento duplicado es el mismo que el original (está dentro del payload guardado).

## ✅ Checklist de Kafka

- [ ] Explicas tópico, partición, offset, grupo, y qué pasa con 4 consumidores y 3 particiones.
- [ ] Sabes por qué la clave es el id del pedido.
- [ ] Puedes producir y consumir desde la CLI y mirar el lag.
- [ ] Sabes cuándo esperar el `send()` y por qué el commit va después de procesar.
- [ ] Configuras reintentos, excepciones no reintentables y DLT.
- [ ] Explicas el problema de la escritura doble y el patrón outbox.
- [ ] Explicas tres técnicas de idempotencia.

---

⬅️ [Errores, reintentos y DLT](05-errores-reintentos-dlt.md) · ➡️ [GraphQL: conceptos](../05-graphql/01-conceptos.md)
