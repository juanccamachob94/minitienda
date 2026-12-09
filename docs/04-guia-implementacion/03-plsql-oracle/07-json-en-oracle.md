# PL/SQL 7 · JSON en Oracle

JSON es el puente entre Java y PL/SQL en este proyecto:

```mermaid
flowchart LR
    J1["Java: List&lt;PricedLine&gt;<br/>→ JSON (Jackson)"] -->|CLOB| T["JSON_TABLE<br/>JSON → filas"]
    T --> P[PL/SQL inserta]
    P --> O["JSON_OBJECT + JSON_ARRAYAGG<br/>filas → JSON"]
    O -->|outbox.payload| K[Kafka]
```

**¿Por qué JSON y no tipos de colección de Oracle?** Pasar un arreglo de objetos desde JDBC a un
tipo `TABLE OF OBJECT` de Oracle requiere crear tipos SQL, mapearlos en Java con clases específicas
del driver… Un `CLOB` con JSON es portable, legible en los logs y fácil de probar en SQL*Plus.

## 1. Leer: `JSON_TABLE` convierte JSON en filas

```sql
SELECT jt.*
  FROM JSON_TABLE(
         '[{"sku":"KB-001","quantity":2,"unitPrice":1299},
           {"sku":"MS-001","quantity":1,"unitPrice":649}]',
         '$[*]'                                         -- ruta: cada elemento del arreglo raíz
         COLUMNS (
           sku        VARCHAR2(20) PATH '$.sku',        -- ruta relativa a cada elemento
           quantity   NUMBER       PATH '$.quantity',
           unit_price NUMBER       PATH '$.unitPrice'
         )) jt;
```

```text
SKU      QUANTITY UNIT_PRICE
-------- -------- ----------
KB-001          2       1299
MS-001          1        649
```

| Parte | Significado |
|---|---|
| `'$[*]'` | `$` = raíz; `[*]` = cada elemento del arreglo. Genera una fila por elemento |
| `PATH '$.sku'` | Dónde está el valor dentro de cada elemento |
| Tipo de cada columna | Oracle convierte. Si un campo falta → `NULL` (por eso validamos `IS NULL`) |

Opciones útiles:

```sql
COLUMNS (
  idx       FOR ORDINALITY,                                 -- número de fila (1, 2, 3…)
  sku       VARCHAR2(20) PATH '$.sku' ERROR ON ERROR,        -- falla en vez de NULL si no convierte
  NESTED PATH '$.tags[*]' COLUMNS (tag VARCHAR2(20) PATH '$') -- arreglos anidados
)
```

Y como es una tabla, admite `GROUP BY`, `ORDER BY`, `JOIN`… `parse_items` agrupa SKU repetidos:

```sql
SELECT jt.sku, SUM(jt.quantity)
  BULK COLLECT INTO l_lines
  FROM JSON_TABLE(p_items_json, '$[*]' COLUMNS (sku VARCHAR2(20) PATH '$.sku', quantity NUMBER PATH '$.quantity')) jt
 GROUP BY jt.sku
 ORDER BY jt.sku;
```

## 2. Escribir: `JSON_OBJECT` y `JSON_ARRAYAGG`

```sql
SELECT JSON_OBJECT('sku' VALUE sku, 'price' VALUE price) AS j
  FROM products
 WHERE category = 'Audio';
-- {"sku":"HS-001","price":1799}
-- {"sku":"SPK-001","price":1499}

SELECT JSON_ARRAYAGG(JSON_OBJECT('sku' VALUE sku) ORDER BY sku) AS j
  FROM products
 WHERE category = 'Audio';
-- [{"sku":"HS-001"},{"sku":"SPK-001"}]
```

| Función | Hace |
|---|---|
| `JSON_OBJECT('k' VALUE v, …)` | Un objeto por fila |
| `JSON_ARRAYAGG(expr ORDER BY …)` | **Agrega** varias filas en un arreglo (como `SUM`, pero para JSON) |
| `JSON_ARRAY(a, b, c)` | Un arreglo con valores sueltos |
| `RETURNING CLOB` | Sin esto, el resultado es `VARCHAR2(4000)`: un pedido grande no cabría |
| `FORMAT JSON` | "Este valor ya es JSON: insértalo tal cual", no como texto entre comillas |

### El evento `OrderCreated` en una sola consulta

```sql
SELECT JSON_OBJECT(
         'eventId'       VALUE l_event_id,
         'eventType'     VALUE 'OrderCreated',
         'occurredAt'    VALUE l_now,
         'orderId'       VALUE o.id,
         'customerEmail' VALUE o.customer_email,
         'total'         VALUE o.total,
         'items'         VALUE (
            SELECT JSON_ARRAYAGG(
                     JSON_OBJECT('sku' VALUE i.sku, 'quantity' VALUE i.quantity, 'unitPrice' VALUE i.unit_price)
                     ORDER BY i.sku
                     RETURNING CLOB)
              FROM order_items i
             WHERE i.order_id = o.id) FORMAT JSON      -- ← sin esto, "items" sería un string escapado
         RETURNING CLOB)
  INTO l_payload
  FROM orders o
 WHERE o.id = p_order_id;
```

🧪 Quita el `FORMAT JSON` en una copia de la consulta y mira el resultado: `"items":"[{\"sku\"..."`.

### `RETURNING CLOB` solo dentro de SQL

```sql
-- ❌ PLS-00684 en una asignación PL/SQL
l_payload := JSON_OBJECT('a' VALUE 1 RETURNING CLOB);

-- ✅ dentro de una sentencia SQL
SELECT JSON_OBJECT('a' VALUE 1 RETURNING CLOB) INTO l_payload FROM dual;
```

Por eso `change_status` usa `SELECT … INTO … FROM dual`. (`DUAL` es una tabla de una fila que
existe justo para esto.)

## 3. Validar y consultar JSON guardado

```sql
-- La columna rechaza texto que no sea JSON válido
payload CLOB NOT NULL CONSTRAINT ck_outbox_payload CHECK (payload IS JSON)
```

```sql
-- make sql-orders
SELECT o.id,
       JSON_VALUE(o.payload, '$.eventType')        AS tipo,
       JSON_VALUE(o.payload, '$.total' RETURNING NUMBER) AS total,
       JSON_QUERY(o.payload, '$.items')             AS items
  FROM outbox o
 ORDER BY o.id DESC
 FETCH FIRST 3 ROWS ONLY;

-- Notación de punto (requiere alias y la restricción IS JSON)
SELECT o.payload.customerEmail FROM outbox o FETCH FIRST 1 ROW ONLY;
```

| Función | Devuelve |
|---|---|
| `JSON_VALUE(doc, ruta)` | Un **escalar** (texto, número) |
| `JSON_QUERY(doc, ruta)` | Un **fragmento** JSON (objeto o arreglo) |
| `JSON_EXISTS(doc, ruta)` | Condición: ¿existe? |
| `JSON_SERIALIZE(doc PRETTY)` | El documento formateado |

Oracle 23ai además trae el tipo nativo `JSON` (binario, más rápido) y las *JSON Relational
Duality Views*. Aquí se usa `CLOB` + `IS JSON` por compatibilidad con versiones anteriores, que es
lo que encontrarás en la mayoría de empresas.

## Para recordar

- 💡 `JSON_TABLE` = JSON → filas (con `COLUMNS ... PATH`).
- 💡 `JSON_OBJECT` + `JSON_ARRAYAGG` = filas → JSON; `FORMAT JSON` para anidar.
- 💡 `RETURNING CLOB` para documentos grandes, y solo dentro de SQL.
- 💡 `IS JSON` como restricción; `JSON_VALUE`/`JSON_QUERY` para consultar.

---

⬅️ [Triggers, vistas e identity](06-triggers-vistas-identity.md) · ➡️ [Transacciones y bloqueos](08-transacciones-y-bloqueos.md)
