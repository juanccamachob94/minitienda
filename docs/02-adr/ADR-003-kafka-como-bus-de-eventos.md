# ADR-003 · Kafka como bus de eventos entre servicios

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- Crear un pedido no debe esperar a que el inventario lo verifique ni a que se envíe un correo
  (HU-03: el cliente ve su pedido de inmediato).
- Un mismo hecho ("se creó un pedido") interesa a **varios** servicios: inventario, notificaciones
  y, más adelante, analítica o facturación. El productor no debería conocer a cada interesado.
- Los eventos de un mismo pedido deben procesarse **en orden**.
- Si un consumidor está caído, los mensajes no deben perderse: deben esperarlo.

## Decisión

1. Usaremos **Apache Kafka 4** en modo **KRaft** (sin ZooKeeper), un solo broker en desarrollo.
2. Tópicos por **tipo de evento**, con prefijo de dominio:

   | Tópico | Productor | Consumidores (grupo) |
   |---|---|---|
   | `shop.orders.created` | order-service | inventory-service, notification-service |
   | `shop.inventory.results` | inventory-service | order-service |
   | `shop.orders.status-changed` | order-service | notification-service, graphql-gateway |

3. **3 particiones** por tópico y **la clave del mensaje es el id del pedido**: todos los eventos de
   un pedido van a la misma partición y se leen en orden.
4. Los mensajes son **JSON en texto** (`StringSerializer`). Cada servicio convierte a/desde su
   propio `record` Java. No se usan cabeceras de tipo de Java (`__TypeId__`) para no acoplar
   servicios a nombres de clases ajenas.
5. Los tópicos se crean **explícitamente** con un script (`kafka-init`); la creación automática
   está desactivada.
6. Retención de 7 días.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **REST síncrono en cadena** (order → inventory → notification) | Acopla en el tiempo: si notificaciones está caído, no se pueden crear pedidos. Y cada nuevo interesado obliga a cambiar order-service. |
| **RabbitMQ** | Muy buena cola de mensajes. Pero los mensajes se borran al consumirse (no hay "releer"), el modelo de grupos/particiones es distinto, y el objetivo es aprender Kafka. |
| **Un solo tópico `shop.events` con todos los tipos** | Obliga a cada consumidor a leer y descartar lo que no le interesa, y mezcla retenciones y volúmenes distintos. |
| **Avro + Schema Registry** | Es lo profesional para contratos que evolucionan, pero agrega otro componente y otra curva de aprendizaje. Se menciona como siguiente paso. |
| **Kafka con ZooKeeper** | Obsoleto: Kafka 4 eliminó ZooKeeper. |

## Consecuencias

**Positivas**
- Desacoplamiento en el tiempo y en el espacio: el productor no sabe quién consume.
- Agregar un consumidor (p. ej. analítica) no requiere tocar a nadie: un grupo nuevo.
- Los mensajes se conservan 7 días: se puede reprocesar ("rebobinar" un grupo).
- Orden garantizado por pedido gracias a la clave.

**Negativas**
- **Entrega "al menos una vez"**: un mensaje puede llegar repetido → los consumidores deben ser
  idempotentes ([ADR-005](ADR-005-idempotencia-y-dlt.md)).
- **Problema de la doble escritura** (guardar en la base Y publicar en Kafka) → se resuelve con el
  outbox ([ADR-004](ADR-004-transactional-outbox.md)).
- Consistencia eventual y depuración distribuida.
- Un broker sin réplicas en desarrollo: no representa la tolerancia a fallos de producción
  (allí se usan 3 brokers y `replication.factor=3`).

---

⬅️ [ADR-002](ADR-002-oracle-y-logica-en-plsql.md) · ➡️ [ADR-004](ADR-004-transactional-outbox.md)
