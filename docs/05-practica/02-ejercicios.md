# Práctica 2 · Ejercicios

Ordenados de menor a mayor dificultad. Cada uno indica qué tecnologías practica, qué construir,
pistas y cómo saber que terminaste. **No hay soluciones escritas a propósito**: el código existente
es tu referencia, y cada ejercicio se parece a algo que ya está hecho.

Consejo: crea una rama por ejercicio (`git switch -c ej-01-marca`).

| # | Ejercicio | Spring Boot | PL/SQL | Kafka | GraphQL | React | Dificultad |
|---|---|:-:|:-:|:-:|:-:|:-:|:-:|
| 1 | Marca del producto de punta a punta | ✔ | ✔ | | ✔ | ✔ | ⭐ |
| 2 | Cancelar un pedido (saga con compensación) | ✔ | ✔ | ✔ | ✔ | ✔ | ⭐⭐⭐ |
| 3 | Reporte "productos más vendidos" | ✔ | ✔ | | ✔ | ✔ | ⭐⭐ |
| 4 | Outbox con varias instancias (`SKIP LOCKED`) | ✔ | ✔ | ✔ | | | ⭐⭐ |
| 5 | Reserva en Java con JPA y bloqueo pesimista | ✔ | | ✔ | | | ⭐⭐ |
| 6 | Reprocesar la DLT | ✔ | | ✔ | | | ⭐⭐ |
| 7 | Alerta en vivo de stock bajo | ✔ | ✔ | ✔ | ✔ | ✔ | ⭐⭐⭐ |
| 8 | Pruebas de integración con Testcontainers | ✔ | ✔ | ✔ | | | ⭐⭐ |
| 9 | Tipos generados con GraphQL Code Generator | | | | ✔ | ✔ | ⭐ |
| 10 | Timeouts y circuit breaker | ✔ | | | ✔ | | ⭐⭐ |
| 11 | Pruebas de componentes React | | | | | ✔ | ⭐ |
| 12 | Paginación de pedidos | ✔ | | | ✔ | ✔ | ⭐⭐ |

---

## Ejercicio 1 · Marca del producto de punta a punta ⭐

**Objetivo**: recorrer todas las capas agregando un campo `brand` (marca) a los productos.

1. **Flyway**: `V5__marca_producto.sql` en inventory-service: `ALTER TABLE products ADD brand
   VARCHAR2(40)`, `UPDATE` con marcas para los 10 productos, y recrea `v_catalog` con la columna.
2. **inventory-service**: agrega `brand` al record `Product` (el `JdbcClient` lo mapea solo).
3. **gateway**: `brand: String` en el tipo `Product` del esquema y en el record del cliente.
4. **store-web**: agrega `brand` al fragmento `ProductFields`, al tipo TS y muéstralo en `ProductCard`.

✅ **Terminado cuando**: la tarjeta muestra la marca, `make smoke` pasa y `make test` pasa.

💡 Pregúntate: ¿por qué **no** hay que tocar order-service? (Pista: `ProductInfo`.)

---

## Ejercicio 2 · Cancelar un pedido (saga con compensación) ⭐⭐⭐

**Objetivo**: permitir cancelar un pedido CONFIRMED y **devolver el stock**. Es el patrón **saga**:
una transacción de negocio repartida entre servicios, donde los pasos se deshacen con
**compensaciones**.

```mermaid
sequenceDiagram
    participant W as store-web
    participant O as order-service
    participant K as Kafka
    participant I as inventory-service
    W->>O: mutation cancelOrder(id)
    O->>O: CHANGE_STATUS(id, CANCELLED) + outbox OrderStatusChanged
    O->>K: shop.orders.status-changed (CANCELLED)
    K->>I: OrderStatusChanged CANCELLED
    I->>I: PKG_INVENTORY.RELEASE_STOCK(id)
```

1. **ORDERS**: nueva migración que amplía el `CHECK` de `status` con `CANCELLED` y una nueva
   versión de `PKG_ORDERS` (`V5__...`, con `CREATE OR REPLACE`) que permita `CONFIRMED → CANCELLED`.
2. **order-service**: `POST /api/orders/{id}/cancel` (409 si la transición no es válida).
3. **INVENTORY**: `PKG_INVENTORY.RELEASE_STOCK(p_order_id)`: lee `reservation_lines`, devuelve las
   unidades de `reserved` a `available` (en orden de SKU, `FOR UPDATE`), y marca la reserva como
   `RELEASED` (amplía su `CHECK`). **Idempotente**: si ya está `RELEASED`, no hace nada.
4. **inventory-service**: nuevo `@KafkaListener` sobre `shop.orders.status-changed` (grupo
   `inventory-service`) que, si `status = CANCELLED`, llama a `RELEASE_STOCK`.
5. **gateway**: `cancelOrder(id: ID!): Order!` y `CANCELLED` en el enum.
6. **store-web**: botón "Cancelar" en el detalle si el pedido está CONFIRMED.
7. **notification-service**: correo "Tu pedido fue cancelado".

✅ **Terminado cuando**: cancelar devuelve exactamente las unidades; cancelar dos veces no
devuelve el doble; forzar un duplicado del evento (como en el recorrido guiado) no devuelve el doble.

💡 Piensa: ¿qué pasa si se cancela un pedido **PENDING** cuya reserva aún no llegó? (Carrera
entre `OrderCreated` y `CANCELLED`: ¿qué debería hacer `RESERVE_STOCK` si encuentra el pedido
ya cancelado? Investiga "saga: semantic lock".)

---

## Ejercicio 3 · Reporte "productos más vendidos" ⭐⭐

1. **PL/SQL**: `PKG_ORDERS.TOP_PRODUCTS(p_days, p_limit) RETURN SYS_REFCURSOR` con `SUM(quantity)`
   y `SUM(line_total)` de pedidos CONFIRMED, `FETCH FIRST p_limit ROWS ONLY`.
2. **order-service**: `GET /api/reports/top-products?days=30&limit=5` (como `ReportRepository`).
3. **gateway**: `topProducts(days: Int = 30, limit: Int = 5): [TopProduct!]!` y un campo
   `TopProduct.product: Product` resuelto con `@BatchMapping`.
4. **store-web**: panel en Admin.

✅ Prueba el SQL primero en SQL*Plus con `VARIABLE rc REFCURSOR` / `PRINT rc`.

---

## Ejercicio 4 · Outbox con varias instancias (`SKIP LOCKED`) ⭐⭐

**Problema**: con 2 instancias de order-service, ambas leen las mismas filas pendientes y publican
cada evento **dos veces** (y posiblemente en desorden).

1. Reproduce: arranca una segunda instancia desde el IDE (`SERVER_PORT=9081`) y observa duplicados
   en `make consume TOPIC=shop.orders.created`.
2. Cambia el relay para que cada instancia **reclame** sus filas en una transacción:

   ```sql
   SELECT id, aggregate_id, event_type, topic, payload
     FROM outbox
    WHERE published_at IS NULL
    ORDER BY id
      FOR UPDATE SKIP LOCKED
    FETCH FIRST :limit ROWS ONLY    -- ⚠️ en Oracle FETCH FIRST y FOR UPDATE no combinan: investiga la alternativa
   ```

3. El método debe ser `@Transactional` (los bloqueos viven mientras dure la transacción).

✅ **Terminado cuando**: con 2 instancias, cada evento se publica una vez.

💡 Debate: ¿se mantiene el **orden por pedido** si dos instancias publican eventos del mismo
pedido en paralelo? ¿Cómo lo garantizarías? (Pistas: particionar el outbox por
`MOD(aggregate_id, n)`, o un único publicador elegido por *leader election*, o CDC.)

---

## Ejercicio 5 · Reserva en Java con JPA y bloqueo pesimista ⭐⭐

**Objetivo**: implementar la alternativa descartada en [ADR-002](../02-adr/ADR-002-oracle-y-logica-en-plsql.md)
para comparar ambos estilos.

1. En inventory-service, agrega `spring-boot-starter-data-jpa` y entidades `StockEntity`,
   `ReservationEntity`.
2. Repositorio con bloqueo:

   ```java
   @Lock(LockModeType.PESSIMISTIC_WRITE)
   @Query("SELECT s FROM StockEntity s WHERE s.sku IN :skus ORDER BY s.sku")
   List<StockEntity> lockAll(Collection<String> skus);
   ```

3. `JavaStockReservationService` con la misma semántica: idempotencia, todo o nada, rechazo con
   motivo. Actívalo con una propiedad (`app.reservation.engine=java|plsql`) y `@ConditionalOnProperty`.
4. Activa `show-sql` y compara el SQL generado (`SELECT ... FOR UPDATE`).

✅ `make smoke` pasa con ambos motores.

💡 Compara: líneas de código, viajes a la base por pedido, dónde quedan las reglas, cómo se prueba
cada uno.

---

## Ejercicio 6 · Reprocesar la DLT ⭐⭐

**Objetivo**: un endpoint de administración que relea `<tópico>-dlt` y republique en el tópico original.

1. En notification-service: `POST /admin/dlt/replay?topic=shop.orders.created-dlt`.
2. Usa un `Consumer` creado con `ConsumerFactory` (grupo `dlt-replayer`), haz `poll`, y por cada
   registro publica en el tópico de la cabecera `kafka_dlt-original-topic` con la misma clave.
3. Confirma los offsets al final.

✅ Haz rebotar un correo (`@rebota.test`), cambia `app.failing-email-domain` a otro valor,
reinicia, ejecuta el reproceso y el correo aparece en la bandeja.

---

## Ejercicio 7 · Alerta en vivo de stock bajo ⭐⭐⭐

**Objetivo**: cuando un producto baja de 5 unidades, el panel de admin muestra una alerta al instante.

1. **inventory-service**: tras reservar, si algún producto quedó bajo el umbral, publica
   `StockLow { sku, available }` en un tópico nuevo `shop.inventory.stock-low` (créalo en
   `create-topics.sh` con su `-dlt`). ¿Directo o con outbox? Argumenta.
2. **gateway**: `Subscription.stockLow: StockLowEvent!` con otro `Sinks.Many`.
3. **store-web**: `useSubscription` en Admin que muestre las alertas.

✅ Compra 9 unidades de `MON-27` (hay 10) y la alerta aparece en Admin.

---

## Ejercicio 8 · Pruebas de integración con Testcontainers ⭐⭐

1. Agrega `spring-boot-testcontainers`, `testcontainers-oracle-free` y `testcontainers-kafka`.
2. `@SpringBootTest` + `@Testcontainers` con `@ServiceConnection` para Oracle y Kafka.
3. Prueba `OrderProcedures` contra Oracle real: crear pedido, transición inválida → excepción.
4. Prueba el flujo `OrderCreatedListener` publicando un mensaje y esperando el resultado (Awaitility).

⚠️ Oracle necesita ~2 GB y tarda en arrancar: usa `withReuse(true)` y una clase base compartida.

---

## Ejercicio 9 · Tipos generados con GraphQL Code Generator ⭐

1. `npm i -D @graphql-codegen/cli @graphql-codegen/client-preset`.
2. `codegen.ts` apuntando a `http://localhost:8080/graphql` (o al archivo `.graphqls`) y a
   `src/**/*.ts(x)`.
3. Reemplaza `gql` por la función `graphql()` generada y borra `src/graphql/types.ts`.

✅ Si cambias un campo del esquema, `npm run build` falla donde corresponde.

---

## Ejercicio 10 · Timeouts y circuit breaker ⭐⭐

1. Simula lentitud: agrega `Thread.sleep(5000)` (temporal) en `ProductController.list`.
2. Observa cómo el gateway y order-service esperan indefinidamente.
3. Configura timeouts en los `RestClient` (`spring.http.clients.connect-timeout` /
   `read-timeout`, o un `ClientHttpRequestFactory`).
4. Agrega Resilience4j (`@CircuitBreaker` con *fallback*) en el gateway para `products`.

✅ Con inventario lento, la tienda responde rápido con un error claro, y tras varios fallos el
circuito se abre (verifícalo en `/actuator/health` o `/actuator/circuitbreakers`).

---

## Ejercicio 11 · Pruebas de componentes React ⭐

1. `npm i -D @testing-library/react @testing-library/jest-dom jsdom`; `environment: 'jsdom'` en la
   config de Vitest.
2. Prueba `ProductCard`: botón deshabilitado si está agotado, `onAdd` llamado al hacer clic.
3. Prueba `CatalogPage` con `MockedProvider` de Apollo devolviendo dos productos.

---

## Ejercicio 12 · Paginación de pedidos ⭐⭐

1. **order-service**: `GET /api/orders?customerEmail=&page=0&size=10` con `Pageable` de Spring Data
   (cuidado: `@EntityGraph` + paginación de colecciones genera un aviso de Hibernate; investiga
   por qué y resuélvelo con dos consultas).
2. **gateway**: `orders(customerEmail, page: Int = 0, size: Int = 10): OrderPage!` con
   `content` y `totalElements`. (Bonus: el estándar *Connections* de Relay con cursores.)
3. **store-web**: botones "Anterior / Siguiente" en Mis pedidos.

---

⬅️ [Recorrido guiado](01-recorrido-guiado.md) · ➡️ [Problemas reales](03-problemas-reales.md)
