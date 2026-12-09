# Kafka 1 · Conceptos fundamentales

## La idea en una frase

Kafka es un **registro (log) distribuido de solo-agregar**: los productores escriben mensajes al
final, y cada consumidor lee a su propio ritmo recordando **por dónde va**. Leer **no borra**.

## Kafka vs una cola tradicional

| | Cola (RabbitMQ, SQS) | Kafka |
|---|---|---|
| Al leer un mensaje… | Desaparece | Se queda (hasta que expire la retención) |
| Varios sistemas interesados | Hay que duplicar colas | Cada **grupo** lee todo, de forma independiente |
| Releer el pasado | No | Sí: mover el offset |
| Orden | Por cola | Por **partición** |
| Pensado para | Repartir tareas | Flujos de **eventos** ("esto pasó") |

## Vocabulario

```mermaid
flowchart LR
    P1[order-service<br/>productor] -->|"key=7"| T
    subgraph T["Tópico shop.orders.created"]
        direction TB
        P0["Partición 0: [m0][m1][m2][m3] →"]
        PA["Partición 1: [m0][m1] →"]
        PB["Partición 2: [m0][m1][m2] →"]
    end
    T --> G1["Grupo inventory-service<br/>(offsets propios)"]
    T --> G2["Grupo notification-service<br/>(offsets propios)"]
```

| Término | Qué es | En MiniTienda |
|---|---|---|
| **Broker** | Un servidor de Kafka | Un solo contenedor `kafka` |
| **Tópico** | Categoría con nombre de mensajes | `shop.orders.created` |
| **Partición** | Subdivisión ordenada de un tópico. La unidad de paralelismo y de orden | 3 por tópico |
| **Offset** | Posición de un mensaje dentro de su partición (0, 1, 2…) | `[shop.orders.created-1@4]` |
| **Mensaje (record)** | Clave + valor + cabeceras + timestamp | clave `"7"`, valor JSON, cabecera `eventType` |
| **Productor** | Quien escribe | `OutboxPublisher`, `InventoryEventPublisher` |
| **Consumidor** | Quien lee | Los `@KafkaListener` |
| **Grupo de consumo** | Conjunto de consumidores que se **reparten** las particiones | `inventory-service`, `order-service`… |
| **Retención** | Cuánto tiempo se guardan los mensajes | 7 días |
| **Réplica / líder** | Copias de una partición en varios brokers | Factor 1 (desarrollo) |

## Las tres reglas que lo explican todo

### Regla 1 · El orden solo se garantiza dentro de una partición

Mensajes de distintas particiones pueden procesarse en cualquier orden relativo.

### Regla 2 · La clave decide la partición

```text
partición = hash(clave) % número_de_particiones
```

Misma clave → misma partición → **orden garantizado para esa clave**. Por eso todos los eventos
usan el **id del pedido** como clave: `OrderCreated(7)` siempre se procesa antes que
`OrderStatusChanged(7)` dentro de cada grupo.

Sin clave, los mensajes se reparten entre particiones y se pierde el orden.

⚠️ Si cambias el número de particiones de un tópico, `hash % n` cambia y una clave puede ir a otra
partición: el orden de esa clave se rompe durante la transición. Elige un número holgado desde el
principio.

### Regla 3 · Dentro de un grupo, cada partición la lee UN solo consumidor

```mermaid
flowchart LR
    subgraph T[Tópico con 3 particiones]
        P0[P0]
        P1[P1]
        P2[P2]
    end
    subgraph G["Grupo notification-service (concurrency = 3)"]
        C1[hilo 1]
        C2[hilo 2]
        C3[hilo 3]
    end
    P0 --> C1
    P1 --> C2
    P2 --> C3
```

| Consumidores en el grupo | Resultado con 3 particiones |
|---|---|
| 1 | Lee las 3 |
| 3 | Una cada uno (paralelismo máximo) |
| 4 | Uno queda **ocioso** |

**Paralelismo máximo de un grupo = número de particiones.**

Y **entre grupos** no hay reparto: cada grupo recibe **todos** los mensajes (*fan-out*). Así
inventory y notification reciben cada `OrderCreated`.

## Offsets y el commit

Cada grupo guarda, por partición, el **offset del siguiente mensaje a leer** en el tópico interno
`__consumer_offsets`. Confirmar ese offset es el **commit**.

```text
Partición 1:  [0][1][2][3][4][5][6]
                          ↑
                  offset confirmado del grupo = 4 → "ya procesé 0..3"
```

- Si el consumidor se cae y vuelve, continúa desde el offset confirmado.
- Si procesó el 4 pero murió **antes** de confirmar, lo volverá a leer → **al menos una vez**.
- `auto-offset-reset: earliest` decide qué hacer si el grupo **no tiene** offset todavía:
  `earliest` = desde el principio; `latest` = solo lo nuevo (lo usa el gateway: no le interesa
  avisar en pantalla de cambios de ayer).

## Rebalanceo

Cuando un consumidor entra o sale del grupo, Kafka **reasigna** las particiones. Lo verás en los
logs al arrancar:

```text
inventory-service: partitions assigned: [shop.orders.created-0, shop.orders.created-1, shop.orders.created-2]
```

Durante el rebalanceo, un mensaje en proceso puede terminar siendo procesado por otro consumidor:
otra razón para la idempotencia.

## Garantías de entrega

| Garantía | Significa | Cómo |
|---|---|---|
| Como mucho una vez | Puede perderse, nunca se repite | Confirmar **antes** de procesar |
| **Al menos una vez** ✅ | Nunca se pierde, puede repetirse | Confirmar **después** de procesar + consumidores idempotentes |
| Exactamente una vez | Ni se pierde ni se repite | Transacciones de Kafka (solo de Kafka a Kafka); en sistemas con base de datos se logra **en efecto** con idempotencia |

## KRaft

Desde Kafka 4 no hay ZooKeeper: los metadatos los gestionan nodos *controller* con Raft. Ver
[docker-dev 3](../01-docker-dev/03-kafka.md).

## Para recordar

- 💡 Leer no borra; cada grupo tiene sus offsets.
- 💡 Orden solo por partición; la clave elige la partición.
- 💡 En un grupo, una partición → un consumidor. Entre grupos → todos reciben todo.
- 💡 Al menos una vez + idempotencia = efecto exactamente una vez.

---

⬅️ [PL/SQL desde Java](../03-plsql-oracle/10-plsql-desde-java.md) · ➡️ [La CLI en la práctica](02-cli-en-practica.md)
