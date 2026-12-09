# TDD 6 · Flujos (diagramas de secuencia)

## 6.1 Crear un pedido: camino feliz

```mermaid
sequenceDiagram
    autonumber
    actor U as Ana (navegador)
    participant W as store-web
    participant G as graphql-gateway
    participant O as order-service
    participant I as inventory-service
    participant DBO as Oracle ORDERS
    participant R as OutboxPublisher
    participant K as Kafka
    participant DBI as Oracle INVENTORY
    participant N as notification-service

    U->>W: Confirmar pedido
    W->>G: mutation placeOrder
    G->>O: POST /api/orders
    O->>I: GET /api/products?sku=KB-001
    I-->>O: [{sku, price: 1299}]
    O->>DBO: PKG_ORDERS.CREATE_ORDER(email, items JSON)
    Note over DBO: INSERT orders (PENDING)<br/>INSERT order_items<br/>UPDATE total<br/>INSERT outbox (OrderCreated)
    DBO-->>O: id = 7 · COMMIT
    O-->>G: 201 {id: 7, status: PENDING}
    G-->>W: data.placeOrder
    W->>G: subscription orderStatusChanged(orderId: 7) (WebSocket)
    R->>DBO: SELECT pendientes del outbox
    R->>K: shop.orders.created key=7
    R->>DBO: UPDATE outbox SET published_at
    par grupo inventory-service
        K->>I: OrderCreated(7)
        I->>DBI: PKG_INVENTORY.RESERVE_STOCK(7, items)
        Note over DBI: SELECT stock FOR UPDATE<br/>UPDATE stock<br/>INSERT reservations
        DBI-->>I: RESERVED · COMMIT
        I->>K: shop.inventory.results key=7 RESERVED
    and grupo notification-service
        K->>N: OrderCreated(7)
        N->>N: 📧 "Recibimos tu pedido #7"
    end
    K->>O: InventoryResult(7, RESERVED)
    O->>DBO: PKG_ORDERS.CHANGE_STATUS(7, CONFIRMED)
    Note over DBO: UPDATE orders<br/>INSERT outbox (OrderStatusChanged)
    R->>K: shop.orders.status-changed key=7
    par
        K->>N: OrderStatusChanged → 📧 "¡Confirmado!"
    and
        K->>G: OrderStatusChanged
        G-->>W: next: {status: CONFIRMED} (WebSocket)
        W-->>U: Badge "Confirmado"
    end
```

## 6.2 Pedido rechazado por falta de stock

Igual que 6.1 hasta el paso de inventario:

```mermaid
sequenceDiagram
    participant K as Kafka
    participant I as inventory-service
    participant DB as Oracle INVENTORY
    participant O as order-service
    K->>I: OrderCreated(8: LTD-001 x1)
    I->>DB: RESERVE_STOCK
    Note over DB: SAVEPOINT sp_before_reserve<br/>SELECT available FOR UPDATE → 0<br/>0 < 1 → RAISE e_reject<br/>ROLLBACK TO sp_before_reserve<br/>INSERT reservations (REJECTED, motivo)
    DB-->>I: REJECTED "Stock insuficiente para LTD-001: pedidos 1, disponibles 0"
    I->>K: shop.inventory.results REJECTED
    K->>O: InventoryResult(8, REJECTED)
    O->>O: CHANGE_STATUS(8, REJECTED, motivo)
```

**Todo o nada**: si el pedido tenía 3 líneas y la tercera no alcanzaba, el `ROLLBACK TO` deshace
los descuentos de las dos primeras.

## 6.3 Dos pedidos compiten por la última unidad

```mermaid
sequenceDiagram
    participant A as Consumidor (partición 0)<br/>pedido 10: MON-32 x2
    participant B as Consumidor (partición 1)<br/>pedido 11: MON-32 x1
    participant DB as Oracle (stock MON-32 = 2)
    A->>DB: SELECT available FROM stock WHERE sku='MON-32' FOR UPDATE
    DB-->>A: 2 (fila bloqueada por A)
    B->>DB: SELECT ... FOR UPDATE
    Note over B,DB: B ESPERA: la fila está bloqueada
    A->>DB: UPDATE available = 0 · COMMIT
    DB-->>B: 0 (B obtiene el bloqueo y lee el valor YA confirmado)
    B->>B: 0 < 1 → REJECTED
```

Sin `FOR UPDATE`, ambos leerían 2 y ambos venderían: **sobreventa**. Además, `RESERVE_STOCK`
bloquea las filas **siempre en orden de SKU** para que dos pedidos con varios productos nunca se
esperen mutuamente en ciclo (*deadlock*).

## 6.4 Evento duplicado (idempotencia)

```mermaid
sequenceDiagram
    participant R as OutboxPublisher
    participant K as Kafka
    participant I as inventory-service
    participant DB as Oracle
    R->>K: send OrderCreated(12)
    K-->>R: ack
    Note over R: 💥 el proceso muere ANTES del UPDATE published_at
    Note over R: reinicia
    R->>K: send OrderCreated(12) otra vez
    K->>I: OrderCreated(12) (1.ª vez)
    I->>DB: RESERVE_STOCK → RESERVED (descuenta)
    K->>I: OrderCreated(12) (2.ª vez)
    I->>DB: RESERVE_STOCK
    Note over DB: SELECT FROM reservations WHERE order_id=12<br/>→ existe: o_replayed = 1, NO descuenta
    DB-->>I: RESERVED (replayed)
    I->>K: InventoryResult(12, RESERVED) otra vez
    Note over K: order-service: CHANGE_STATUS → 0 (ya CONFIRMED) → ignora
```

## 6.5 Fallo transitorio y Dead Letter Topic

```mermaid
sequenceDiagram
    participant K as Kafka
    participant N as notification-service
    participant DLT as shop.orders.created-dlt
    K->>N: OrderCreated (email x@rebota.test)
    N--xN: EmailBouncedException
    Note over N: espera 1 s
    N--xN: reintento 1 falla
    Note over N: espera 2 s
    N--xN: reintento 2 falla
    Note over N: espera 4 s
    N--xN: reintento 3 falla
    N->>DLT: publica el mensaje original + cabeceras de la excepción
    Note over N: confirma el offset y sigue con el siguiente mensaje
```

Pruébalo creando un pedido con un email `@rebota.test` (ver [recorrido guiado](../05-practica/01-recorrido-guiado.md)).

## 6.6 La carrera de la suscripción (y cómo la resuelve el frontend)

```mermaid
sequenceDiagram
    participant W as OrderDetailPage
    participant G as gateway
    W->>G: placeOrder → PENDING
    Note over G: ~1 s después: CONFIRMED<br/>(evento emitido a 0 suscriptores)
    W->>G: abre la suscripción (tarde)
    Note over W: ¡nunca llegará el evento!
    W->>G: query order (fetchPolicy cache-and-network)
    G-->>W: CONFIRMED ✔
    Note over W: y si siguiera PENDING: polling cada 3 s hasta un estado final
```

💡 **Una suscripción solo ve el futuro.** Siempre combínala con una lectura del estado actual.

## 6.7 Kafka caído al crear un pedido

1. `CREATE_ORDER` hace COMMIT normalmente (el pedido y su evento quedan en la base).
2. El `OutboxPublisher` falla al enviar, registra un WARN y **se detiene en ese mensaje**.
3. Cada 500 ms lo reintenta. Cuando Kafka vuelve, publica todo lo acumulado **en orden**.
4. El cliente vio su pedido PENDING durante más tiempo, pero **nada se perdió**.

🧪 Compruébalo: `docker compose stop kafka`, crea un pedido, mira la tabla `outbox`
(`published_at` en NULL), `docker compose start kafka` y observa cómo se publica.

---

⬅️ [5 · API GraphQL](05-api-graphql.md) · ➡️ [7 · Errores y resiliencia](07-errores-y-resiliencia.md)
