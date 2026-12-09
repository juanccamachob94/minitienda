# PL/SQL 9 · Construir los esquemas paso a paso (y probarlos en SQL*Plus)

Este capítulo aplica todo lo anterior. La recomendación es escribir y **probar cada migración en
SQL*Plus** antes de conectarla a Spring: así, cuando llegues a Java, ya sabes que la base funciona.

> Si los servicios ya están corriendo, Flyway ya creó todo. Puedes leer los archivos y ejecutar
> solo las **pruebas** de cada paso. Para construir desde cero en un esquema vacío, mira el final.

## Parte A · Esquema INVENTORY

Archivos en `inventory-service/src/main/resources/db/migration/`.

### Paso A1 · Tablas (`V1__crear_tablas.sql`)

`products`, `stock`, `reservations`, `reservation_lines`, `stock_movements`. Lo importante:

```sql
CREATE TABLE stock (
  sku        VARCHAR2(20) CONSTRAINT pk_stock PRIMARY KEY
                          CONSTRAINT fk_stock_product REFERENCES products (sku),
  available  NUMBER(10)   DEFAULT 0 NOT NULL CONSTRAINT ck_stock_available CHECK (available >= 0),
  reserved   NUMBER(10)   DEFAULT 0 NOT NULL CONSTRAINT ck_stock_reserved  CHECK (reserved  >= 0),
  updated_at TIMESTAMP    DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE TABLE reservations (
  order_id    NUMBER(19)    CONSTRAINT pk_reservations PRIMARY KEY,   -- ← idempotencia
  status      VARCHAR2(10)  NOT NULL CONSTRAINT ck_reservations_status CHECK (status IN ('RESERVED', 'REJECTED')),
  reason      VARCHAR2(400),
  created_at  TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL
);
```

💡 **Nombra todas las restricciones** (`pk_stock`, `ck_stock_available`). Sin nombre, Oracle
inventa `SYS_C008123` y el error `ORA-02290: check constraint (INVENTORY.SYS_C008123) violated`
no te dice nada.

🧪 Prueba la defensa de la base:

```sql
UPDATE stock SET available = -1 WHERE sku = 'KB-001';
-- ORA-02290: check constraint (INVENTORY.CK_STOCK_AVAILABLE) violated
INSERT INTO stock (sku) VALUES ('NO-EXISTE');
-- ORA-02291: integrity constraint (INVENTORY.FK_STOCK_PRODUCT) violated - parent key not found
```

### Paso A2 · Vista y trigger (`V2__vista_y_trigger.sql`)

`v_catalog` y `trg_stock_movements` ([capítulo 6](06-triggers-vistas-identity.md)).

### Paso A3 · El paquete (`V3__pkg_inventory.sql`)

Escríbelo en este orden, compilando cada vez:

1. **Spec**: constantes y las dos firmas. Compila → `Package created.`
2. **Body vacío**: `restock` y `reserve_stock` con `BEGIN NULL; END;`. Compila.
3. **`restock`**: validar cantidad, `UPDATE`, `SQL%ROWCOUNT`.
4. **`parse_items`** (privada): `JSON_TABLE` + `GROUP BY` + `ORDER BY` + `BULK COLLECT`.
5. **`reserve_stock`**, por partes:

```text
reserve_stock
├── 1. Idempotencia: SELECT de reservations → si existe, devolverlo con o_replayed = 1
├── 2. Validar entrada: parse_items, COUNT = 0 → -20101
├── 3. SAVEPOINT sp_before_reserve
├── 4. Por cada línea (ordenadas por SKU):
│      ├── cantidad válida, si no → -20101
│      ├── SELECT available ... FOR UPDATE   (NO_DATA_FOUND → e_reject "no existe")
│      ├── available < quantity → e_reject "Stock insuficiente…"
│      └── UPDATE stock (available -, reserved +)
├── 5. INSERT reservations RESERVED + FORALL reservation_lines
└── EXCEPTION
       ├── e_reject → ROLLBACK TO + INSERT reservations REJECTED
       └── DUP_VAL_ON_INDEX → (carrera) ROLLBACK TO + devolver la existente, o_replayed = 1
```

### Paso A4 · Datos (`V4__datos_iniciales.sql`)

10 productos. `MON-32` con 2 unidades (concurrencia) y `LTD-001` con 0 (rechazo).

### 🧪 Pruebas del paquete INVENTORY

Ejecuta en `make sql-inventory`. Cada prueba termina en `ROLLBACK` para no ensuciar.

```sql
SET SERVEROUTPUT ON

-- Prueba 1: reserva feliz + idempotencia
DECLARE
  s VARCHAR2(10); r VARCHAR2(400); rep NUMBER;
  l_antes NUMBER; l_despues NUMBER;
BEGIN
  SELECT available INTO l_antes FROM stock WHERE sku = 'PAD-001';

  pkg_inventory.reserve_stock(900001, '[{"sku":"PAD-001","quantity":2}]', s, r, rep);
  DBMS_OUTPUT.PUT_LINE('1.ª vez: ' || s || ' replayed=' || rep);

  pkg_inventory.reserve_stock(900001, '[{"sku":"PAD-001","quantity":2}]', s, r, rep);
  DBMS_OUTPUT.PUT_LINE('2.ª vez: ' || s || ' replayed=' || rep);

  SELECT available INTO l_despues FROM stock WHERE sku = 'PAD-001';
  DBMS_OUTPUT.PUT_LINE('Descontado: ' || (l_antes - l_despues) || ' (debe ser 2, no 4)');
  ROLLBACK;
END;
/

-- Prueba 2: todo o nada
DECLARE
  s VARCHAR2(10); r VARCHAR2(400); rep NUMBER; l_kb NUMBER;
BEGIN
  pkg_inventory.reserve_stock(900002,
    '[{"sku":"KB-001","quantity":1},{"sku":"LTD-001","quantity":1}]', s, r, rep);
  SELECT reserved INTO l_kb FROM stock WHERE sku = 'KB-001';
  DBMS_OUTPUT.PUT_LINE(s || ': ' || r);
  DBMS_OUTPUT.PUT_LINE('KB-001 reservado: ' || l_kb || ' (no debe haber subido)');
  ROLLBACK;
END;
/

-- Prueba 3: SKU repetido se suma
DECLARE
  s VARCHAR2(10); r VARCHAR2(400); rep NUMBER;
BEGIN
  pkg_inventory.reserve_stock(900003,
    '[{"sku":"MON-32","quantity":2},{"sku":"MON-32","quantity":1}]', s, r, rep);
  DBMS_OUTPUT.PUT_LINE(s || ': ' || r);     -- REJECTED: pedidos 3, disponibles 2
  ROLLBACK;
END;
/

-- Prueba 4: errores técnicos
BEGIN
  pkg_inventory.restock('NOPE', 1);
EXCEPTION WHEN OTHERS THEN DBMS_OUTPUT.PUT_LINE(SQLERRM);    -- ORA-20102
END;
/
```

(Si LTD-001 fue reabastecido durante tus pruebas con la UI, la prueba 2 saldrá RESERVED. `make
clean && make up` restaura los datos iniciales.)

## Parte B · Esquema ORDERS

Archivos en `order-service/src/main/resources/db/migration/`.

### Paso B1 · Tablas (`V1__crear_tablas.sql`)

`orders` (IDENTITY, `CHECK` de estados), `order_items` (virtual `line_total`, `UNIQUE (order_id,
sku)`), `order_status_history`, `outbox` (`payload CLOB CHECK (payload IS JSON)`), e índices.

### Paso B2 · Triggers (`V2__triggers.sql`)

`trg_orders_touch` (BEFORE) y `trg_orders_status_history` (AFTER).

### Paso B3 · El paquete (`V3__pkg_orders.sql`)

```text
pkg_orders
├── spec: estados, tópicos, errores -20001..-20003, create_order, change_status, daily_sales
└── body
    ├── privadas: now_iso, new_event_id, enqueue, order_created_payload
    ├── create_order
    │     SAVEPOINT → validar email → INSERT RETURNING → FOR item IN (JSON_TABLE) → total
    │     → enqueue(OrderCreated) → RETURN id
    │     EXCEPTION DUP_VAL_ON_INDEX → -20001 "repite un SKU"; OTHERS → ROLLBACK TO + RAISE
    ├── change_status
    │     SELECT FOR UPDATE (NO_DATA_FOUND → -20002) → mismo estado → RETURN 0
    │     → solo PENDING → CONFIRMED|REJECTED (si no, -20003) → UPDATE → enqueue → RETURN 1
    └── daily_sales → OPEN cursor FOR ... RETURN cursor
```

### 🧪 Pruebas del paquete ORDERS

```sql
-- make sql-orders
SET SERVEROUTPUT ON
DECLARE
  l_id NUMBER; l_r NUMBER; l_total NUMBER; l_eventos NUMBER;
BEGIN
  l_id := pkg_orders.create_order('  Prueba@Test.com ',
            '[{"sku":"KB-001","quantity":2,"unitPrice":1299},{"sku":"MS-001","quantity":1,"unitPrice":649}]');
  SELECT total INTO l_total FROM orders WHERE id = l_id;
  DBMS_OUTPUT.PUT_LINE('Pedido ' || l_id || ' total=' || l_total || ' (debe ser 3247)');

  l_r := pkg_orders.change_status(l_id, 'CONFIRMED');
  DBMS_OUTPUT.PUT_LINE('Cambio: ' || l_r || ' (1)');
  l_r := pkg_orders.change_status(l_id, 'CONFIRMED');
  DBMS_OUTPUT.PUT_LINE('Repetido: ' || l_r || ' (0, idempotente)');

  BEGIN
    l_r := pkg_orders.change_status(l_id, 'REJECTED');
  EXCEPTION WHEN OTHERS THEN DBMS_OUTPUT.PUT_LINE(SQLERRM);   -- ORA-20003
  END;

  SELECT COUNT(*) INTO l_eventos FROM outbox WHERE aggregate_id = l_id;
  DBMS_OUTPUT.PUT_LINE('Eventos en outbox: ' || l_eventos || ' (2)');
  ROLLBACK;
END;
/
```

⚠️ Con order-service corriendo, el `OutboxPublisher` solo ve filas **confirmadas**, así que tus
pruebas con `ROLLBACK` nunca llegan a Kafka. Si haces `COMMIT`, sí se publicarán (e inventario
reservará stock de verdad).

## Construir desde cero en un esquema de práctica

Para practicar sin tocar los esquemas de los servicios, crea un usuario propio:

```bash
docker compose -f docker-dev/compose.yml exec oracle sqlplus -s system/oracle@FREEPDB1 <<'SQL'
CREATE USER practica IDENTIFIED BY practica_pwd QUOTA UNLIMITED ON users;
GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE PROCEDURE, CREATE TRIGGER, CREATE SEQUENCE TO practica;
SQL

docker compose -f docker-dev/compose.yml exec oracle sqlplus practica/practica_pwd@FREEPDB1
```

Y desde SQL*Plus ejecuta cada archivo con `@`, copiándolos antes al contenedor, o pega su contenido.

---

⬅️ [Transacciones y bloqueos](08-transacciones-y-bloqueos.md) · ➡️ [PL/SQL desde Java](10-plsql-desde-java.md)
