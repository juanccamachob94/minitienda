# docker-dev 3 · Kafka 4 (KRaft), creación de tópicos y Kafka UI

> Los conceptos de Kafka (tópicos, particiones, grupos…) se explican a fondo en la
> [guía de Kafka](../04-kafka/01-conceptos.md). Aquí nos centramos en levantarlo.

## Paso 1 · El broker

```yaml
kafka:
  image: apache/kafka:4.4.0
  restart: unless-stopped
  mem_limit: 768m
  environment:
    KAFKA_NODE_ID: 1
    KAFKA_PROCESS_ROLES: broker,controller
    KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
    KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
    KAFKA_LISTENERS: INTERNAL://:19092,EXTERNAL://:9092,CONTROLLER://:9093
    KAFKA_ADVERTISED_LISTENERS: INTERNAL://kafka:19092,EXTERNAL://localhost:${KAFKA_PORT:-9092}
    KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: INTERNAL:PLAINTEXT,EXTERNAL:PLAINTEXT,CONTROLLER:PLAINTEXT
    KAFKA_INTER_BROKER_LISTENER_NAME: INTERNAL
    KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
    KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
    KAFKA_SHARE_COORDINATOR_STATE_TOPIC_REPLICATION_FACTOR: 1
    KAFKA_SHARE_COORDINATOR_STATE_TOPIC_MIN_ISR: 1
    KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS: 0
    KAFKA_AUTO_CREATE_TOPICS_ENABLE: 'false'
    KAFKA_HEAP_OPTS: -Xms256m -Xmx512m
  ports:
    - '${KAFKA_PORT:-9092}:9092'
  volumes:
    - kafka_data:/var/lib/kafka/data
  healthcheck:
    test: ['CMD-SHELL', '/opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:19092 > /dev/null 2>&1']
```

La imagen oficial `apache/kafka` convierte cada variable `KAFKA_ALGO_ASI` en la propiedad
`algo.asi` del archivo de configuración del broker.

### KRaft: adiós ZooKeeper

Antes, Kafka necesitaba otro sistema (ZooKeeper) para guardar sus metadatos (qué tópicos existen,
quién es líder de cada partición). Desde Kafka 4 **solo existe el modo KRaft**: algunos nodos
hacen de **controller** y guardan los metadatos con el protocolo de consenso Raft.

| Variable | Significado |
|---|---|
| `PROCESS_ROLES: broker,controller` | Este único nodo hace los dos papeles (en producción suelen separarse) |
| `NODE_ID: 1` | Identificador del nodo |
| `CONTROLLER_QUORUM_VOTERS: 1@kafka:9093` | Quiénes votan en el consenso: el nodo 1, en `kafka:9093` |

### Listeners: el punto que más confunde

Un cliente de Kafka hace dos pasos:

1. Se conecta al *bootstrap server* que le diste.
2. El broker le responde: "para hablar conmigo, usa **esta** dirección" (la *advertised*).
3. El cliente usa esa dirección de ahí en adelante.

Si el broker anunciara `kafka:19092`, una app en tu Mac no podría resolver el nombre `kafka`. Si
anunciara `localhost:9092`, un contenedor se conectaría a sí mismo. Solución: **dos listeners**.

```mermaid
flowchart LR
    subgraph Mac
        IDE["App en el IDE<br/>bootstrap: localhost:9092"]
    end
    subgraph Docker
        APP["order-service<br/>bootstrap: kafka:19092"]
        K["kafka<br/>INTERNAL :19092 → anuncia kafka:19092<br/>EXTERNAL :9092 → anuncia localhost:9092<br/>CONTROLLER :9093"]
    end
    IDE -- "puerto publicado 9092" --> K
    APP --> K
```

| Variable | Qué define |
|---|---|
| `LISTENERS` | En qué puertos **escucha** y con qué nombre |
| `ADVERTISED_LISTENERS` | Qué dirección **responde** a los clientes de cada listener |
| `LISTENER_SECURITY_PROTOCOL_MAP` | Protocolo de cada listener (`PLAINTEXT` = sin cifrado; en producción, `SSL`/`SASL_SSL`) |
| `INTER_BROKER_LISTENER_NAME` | Cuál usan los brokers entre sí |

### Factores de replicación en 1

Kafka crea tópicos internos (`__consumer_offsets`, estado de transacciones) con 3 réplicas por
defecto. Con un solo broker es imposible, así que se bajan a 1. **Solo en desarrollo.**

### `AUTO_CREATE_TOPICS_ENABLE: false`

Si estuviera activo, publicar en `shop.order.created` (sin la "s") crearía en silencio un tópico
nuevo y nadie lo leería. Desactivado, el productor falla y te enteras.

## Paso 2 · Crear los tópicos con un contenedor "de un solo uso"

```yaml
kafka-init:
  image: apache/kafka:4.4.0
  restart: 'no'
  depends_on:
    kafka:
      condition: service_healthy
  volumes:
    - ./kafka/create-topics.sh:/create-topics.sh:ro
  entrypoint: ['bash', '/create-topics.sh']
```

`docker-dev/kafka/create-topics.sh` (fragmento):

```bash
create() {
  local name=$1 partitions=$2
  shift 2
  "$TOPICS_BIN" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$name" --partitions "$partitions" --replication-factor 1 "$@"
}

create shop.orders.created         3 --config retention.ms=604800000   # 7 días
create shop.orders.status-changed  3 --config retention.ms=604800000
create shop.inventory.results      3 --config retention.ms=604800000

create shop.orders.created-dlt         3
create shop.orders.status-changed-dlt  3
create shop.inventory.results-dlt      3
```

- `--if-not-exists` lo hace **idempotente**: se puede ejecutar cada vez que arrancan las apps.
- Usa la misma imagen de Kafka porque ya trae `kafka-topics.sh`.
- Las apps declaran `kafka-init: condition: service_completed_successfully`: no arrancan sin tópicos.
- Verás un aviso: *"topics with a period ('.') or underscore ('_') could collide"*. Kafka convierte
  `.` en `_` en los nombres de métricas, así que `a.b` y `a_b` chocarían. Usamos solo puntos y
  guiones, así que es inofensivo.

## Paso 3 · Kafka UI

```yaml
kafka-ui:
  image: kafbat/kafka-ui:latest
  environment:
    KAFKA_CLUSTERS_0_NAME: minitienda
    KAFKA_CLUSTERS_0_BOOTSTRAPSERVERS: kafka:19092
  ports:
    - '${KAFKA_UI_PORT:-8090}:8080'
```

Abre http://localhost:8090. Es el fork mantenido de *provectus/kafka-ui*.

## Probarlo

```bash
make infra            # oracle + kafka + kafka-ui, y crea tópicos
make topics           # describe tópicos: particiones, líder, réplicas
```

🧪 **Compruébalo**: escribe y lee un mensaje a mano.

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:19092 --topic shop.orders.created
> hola kafka
# Ctrl+C
make consume TOPIC=shop.orders.created     # lo verás (y verás que no se borró al leerlo)
```

## Para recordar

- 💡 Kafka 4 = KRaft, sin ZooKeeper.
- 💡 Dos listeners: uno para la red de Docker, otro para tu Mac. El cliente usa la dirección **anunciada**.
- 💡 Tópicos creados explícitamente y de forma idempotente.

---

⬅️ [Oracle](02-oracle.md) · ➡️ [Makefile y .env](04-makefile-y-env.md)
