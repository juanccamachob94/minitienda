# Kafka 2 · Kafka con las manos: CLI y Kafka UI

Antes de programar, toca Kafka directamente. Todo esto se ejecuta con el stack levantado
(`make infra` basta).

Define un atajo para no repetir tanto:

```bash
cd docker-dev
k() { docker compose exec kafka /opt/kafka/bin/"$@" --bootstrap-server localhost:19092; }
```

## 1. Tópicos

```bash
k kafka-topics.sh --list
k kafka-topics.sh --describe --topic shop.orders.created
```

```text
Topic: shop.orders.created  PartitionCount: 3  ReplicationFactor: 1  Configs: retention.ms=604800000
    Topic: shop.orders.created  Partition: 0  Leader: 1  Replicas: 1  Isr: 1
    Topic: shop.orders.created  Partition: 1  Leader: 1  Replicas: 1  Isr: 1
    Topic: shop.orders.created  Partition: 2  Leader: 1  Replicas: 1  Isr: 1
```

`Isr` (*in-sync replicas*): réplicas al día. Con `acks=all`, el productor espera a todas ellas.

Crea uno de práctica:

```bash
k kafka-topics.sh --create --topic practica --partitions 3 --replication-factor 1
```

## 2. Producir con clave

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:19092 --topic practica \
  --property parse.key=true --property key.separator=:
```

```text
pedido-1:creado
pedido-2:creado
pedido-1:pagado
pedido-1:enviado
pedido-3:creado
```

(Ctrl+C para salir.)

## 3. Consumir mostrando partición y offset

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:19092 --topic practica --from-beginning \
  --property print.key=true --property print.partition=true --property print.offset=true
```

```text
Partition:2  Offset:0  pedido-1  creado
Partition:2  Offset:1  pedido-1  pagado
Partition:2  Offset:2  pedido-1  enviado
Partition:0  Offset:0  pedido-2  creado
...
```

🔍 Observa: **todos los mensajes de `pedido-1` están en la misma partición y en orden**. El orden
entre `pedido-1` y `pedido-2` en la salida puede variar.

Ejecútalo **otra vez**: los mensajes siguen ahí. Leer no borra.

## 4. Grupos de consumo: reparto y fan-out

Abre **tres terminales**:

```bash
# Terminales 1 y 2: el MISMO grupo
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:19092 --topic practica --group equipo-a \
  --property print.key=true --property print.partition=true

# Terminal 3: OTRO grupo
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:19092 --topic practica --group equipo-b \
  --property print.key=true --property print.partition=true
```

Produce varios mensajes con claves distintas desde una cuarta terminal. Verás:

- Las terminales 1 y 2 **se reparten** los mensajes (cada una tiene sus particiones).
- La terminal 3 los recibe **todos**.

Cierra la terminal 1: tras unos segundos (rebalanceo), la 2 recibe también lo que antes iba a la 1.

## 5. Lag: cuánto le falta a un grupo

```bash
make groups
# o
k kafka-consumer-groups.sh --describe --group inventory-service
```

```text
GROUP              TOPIC                PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG
inventory-service  shop.orders.created  0          5               5               0
inventory-service  shop.orders.created  1          3               3               0
```

`LAG = LOG-END-OFFSET - CURRENT-OFFSET`. Un lag que crece = un consumidor que no da abasto o está caído.

🧪 Detén inventario (`docker compose stop inventory-service`), crea dos pedidos en la tienda y
mira el lag. Arráncalo (`docker compose start inventory-service`) y mira cómo vuelve a 0, y cómo
los pedidos pasan a CONFIRMED.

## 6. Rebobinar: reprocesar el pasado

```bash
# Con el grupo DETENIDO (cierra las terminales de equipo-a)
k kafka-consumer-groups.sh --group equipo-a --topic practica --reset-offsets --to-earliest --execute
```

Vuelve a abrir un consumidor de `equipo-a`: relee todo. Opciones: `--to-earliest`, `--to-latest`,
`--to-offset N`, `--shift-by -2`, `--to-datetime 2026-12-08T00:00:00.000`.

Esto es imposible en una cola tradicional y es muy útil para reconstruir un estado o reprocesar
tras corregir un bug.

## 7. Ver los eventos reales de MiniTienda

```bash
make consume TOPIC=shop.orders.created
make consume TOPIC=shop.orders.status-changed
make consume TOPIC=shop.orders.created-dlt       # mensajes fallidos, con cabeceras de la excepción
```

## 8. Kafka UI

http://localhost:8090 → *minitienda*:

- **Topics** → un tópico → **Messages**: clave, valor, partición, offset y cabeceras (`eventType`).
- **Consumers**: grupos, sus miembros y el lag por partición.
- Puedes **producir** mensajes desde la interfaz (útil para probar un JSON inválido y verlo llegar a la DLT).

## Limpieza

```bash
k kafka-topics.sh --delete --topic practica
```

---

⬅️ [Conceptos](01-conceptos.md) · ➡️ [El productor](03-productor.md)
