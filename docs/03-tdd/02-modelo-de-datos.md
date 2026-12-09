# TDD 2 · Modelo de datos

Una instancia Oracle 23ai Free, base enchufable `FREEPDB1`, **dos esquemas** independientes.
Los usuarios y sus permisos los crea docker-dev (`oracle/initdb/01-schemas.sql`); los objetos los
crea cada servicio con Flyway.

## 2.1 Esquema `INVENTORY` (inventory-service)

```mermaid
erDiagram
    PRODUCTS ||--|| STOCK : "tiene"
    PRODUCTS ||--o{ RESERVATION_LINES : "aparece en"
    RESERVATIONS ||--o{ RESERVATION_LINES : "contiene"
    STOCK ||..o{ STOCK_MOVEMENTS : "trigger registra"

    PRODUCTS {
        VARCHAR2_20 sku PK
        VARCHAR2_100 name
        VARCHAR2_400 description
        VARCHAR2_40 category
        NUMBER_10_2 price "CHECK > 0"
        TIMESTAMP created_at
    }
    STOCK {
        VARCHAR2_20 sku PK,FK
        NUMBER_10 available "CHECK >= 0"
        NUMBER_10 reserved "CHECK >= 0"
        TIMESTAMP updated_at
    }
    RESERVATIONS {
        NUMBER_19 order_id PK "clave de idempotencia"
        VARCHAR2_10 status "RESERVED | REJECTED"
        VARCHAR2_400 reason
        TIMESTAMP created_at
    }
    RESERVATION_LINES {
        NUMBER_19 order_id PK,FK
        VARCHAR2_20 sku PK,FK
        NUMBER_10 quantity "CHECK > 0"
    }
    STOCK_MOVEMENTS {
        NUMBER_19 id PK "IDENTITY"
        VARCHAR2_20 sku
        NUMBER_10 delta_available
        NUMBER_10 delta_reserved
        TIMESTAMP moved_at
    }
```

| Objeto | Tipo | Propósito |
|---|---|---|
| `V_CATALOG` | Vista | `products JOIN stock`; lo que lee Java |
| `TRG_STOCK_MOVEMENTS` | Trigger AFTER UPDATE FOR EACH ROW | Registra cada cambio de `available`/`reserved` |
| `PKG_INVENTORY.RESERVE_STOCK` | Procedimiento | Reserva todo-o-nada, idempotente |
| `PKG_INVENTORY.RESTOCK` | Procedimiento | Suma unidades disponibles |

### Decisiones de modelado

- **`sku` como clave natural**: el negocio ya identifica los productos así; un id numérico extra no
  aporta nada aquí.
- **`stock` separado de `products`**: el catálogo cambia poco y el stock cambia mucho. Separarlos
  reduce bloqueos sobre los datos del catálogo y deja clara la responsabilidad.
- **`reserved`**: no se borra el stock al reservar, se mueve de `available` a `reserved`. Así se
  sabe cuánto está comprometido y se podría liberar (compensación).
- **`reservations` con `order_id` como PK** también para los rechazos: recordar los rechazos es lo
  que hace idempotente el rechazo.

## 2.2 Esquema `ORDERS` (order-service)

```mermaid
erDiagram
    ORDERS ||--|{ ORDER_ITEMS : "tiene"
    ORDERS ||--o{ ORDER_STATUS_HISTORY : "trigger registra"
    ORDERS ||..o{ OUTBOX : "aggregate_id"

    ORDERS {
        NUMBER_19 id PK "IDENTITY"
        VARCHAR2_200 customer_email
        VARCHAR2_10 status "PENDING | CONFIRMED | REJECTED"
        VARCHAR2_400 status_reason
        NUMBER_12_2 total
        TIMESTAMP created_at
        TIMESTAMP updated_at "trigger BEFORE UPDATE"
    }
    ORDER_ITEMS {
        NUMBER_19 id PK "IDENTITY"
        NUMBER_19 order_id FK
        VARCHAR2_20 sku "UNIQUE(order_id, sku)"
        NUMBER_10 quantity "CHECK > 0"
        NUMBER_10_2 unit_price "foto del precio"
        NUMBER_12_2 line_total "VIRTUAL = quantity * unit_price"
    }
    ORDER_STATUS_HISTORY {
        NUMBER_19 id PK
        NUMBER_19 order_id FK
        VARCHAR2_10 old_status
        VARCHAR2_10 new_status
        TIMESTAMP changed_at
    }
    OUTBOX {
        NUMBER_19 id PK "orden de publicación"
        NUMBER_19 aggregate_id "id del pedido = clave Kafka"
        VARCHAR2_50 event_type
        VARCHAR2_100 topic
        CLOB payload "CHECK IS JSON"
        TIMESTAMP created_at
        TIMESTAMP published_at "NULL = pendiente"
    }
```

| Objeto | Tipo | Propósito |
|---|---|---|
| `IX_ORDERS_CUSTOMER` | Índice (`customer_email, created_at`) | "Mis pedidos" ordenado por fecha |
| `IX_OUTBOX_PENDING` | Índice (`published_at, id`) | Encontrar rápido lo pendiente |
| `TRG_ORDERS_TOUCH` | Trigger BEFORE UPDATE | Mantiene `updated_at` |
| `TRG_ORDERS_STATUS_HISTORY` | Trigger AFTER INSERT OR UPDATE OF status | Historial |
| `PKG_ORDERS.CREATE_ORDER` | Función → `NUMBER` | Crea pedido + líneas + total + evento outbox |
| `PKG_ORDERS.CHANGE_STATUS` | Función → `NUMBER` (1/0) | Máquina de estados + evento outbox |
| `PKG_ORDERS.DAILY_SALES` | Función → `SYS_REFCURSOR` | Reporte de ventas confirmadas por día |

### Decisiones de modelado

- **`order_items.sku` sin FK**: el producto vive en otro esquema/servicio. La integridad entre
  servicios no se puede garantizar con una FK; se garantiza validando contra el catálogo al crear.
- **`unit_price` es una foto**: el pedido conserva lo que pagó el cliente (HU-06).
- **`line_total` virtual**: imposible que se desincronice.
- **`total` almacenado** (no virtual): se calcula una vez al crear y es lo que se reporta.
- **IDENTITY y huecos**: los ids generados pueden saltar números (Oracle reserva bloques en caché, y
  un INSERT revertido consume su número). Es normal y no debe usarse el id como "contador de pedidos".

### Máquina de estados del pedido

```mermaid
stateDiagram-v2
    [*] --> PENDING : CREATE_ORDER
    PENDING --> CONFIRMED : inventario RESERVED
    PENDING --> REJECTED : inventario REJECTED
    CONFIRMED --> [*]
    REJECTED --> [*]
```

Cualquier otra transición lanza `ORA-20003`. Repetir la misma transición devuelve 0 (idempotente).

## 2.3 Errores de negocio definidos en PL/SQL

| Código | Paquete | Significado | HTTP | GraphQL |
|---|---|---|---|---|
| `ORA-20001` | PKG_ORDERS | Pedido inválido (email, líneas, SKU repetido) | 400 | `BAD_REQUEST` |
| `ORA-20002` | PKG_ORDERS | Pedido inexistente | 404 | `null` / `NOT_FOUND` |
| `ORA-20003` | PKG_ORDERS | Transición de estado inválida | 409 | `BAD_REQUEST` |
| `ORA-20101` | PKG_INVENTORY | Entrada inválida (cantidad ≤ 0, sin líneas) | 400 | `BAD_REQUEST` |
| `ORA-20102` | PKG_INVENTORY | Producto inexistente (en `RESTOCK`) | 404 | `NOT_FOUND` |

Nota: en `RESERVE_STOCK` un producto inexistente o sin stock **no es un error**: es un resultado de
negocio válido (`REJECTED` con motivo).

## 2.4 Usuarios y permisos

```sql
CREATE USER orders IDENTIFIED BY orders_pwd DEFAULT TABLESPACE users QUOTA UNLIMITED ON users;
GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
      CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE TO orders;
-- igual para inventory
```

Principio de **mínimo privilegio**: ni `DBA` ni `RESOURCE`, solo lo que el servicio necesita para
crear sus propios objetos. Ninguno tiene `SELECT` sobre el esquema del otro.

---

⬅️ [1 · Arquitectura](01-arquitectura.md) · ➡️ [3 · Contratos de eventos](03-contratos-de-eventos.md)
