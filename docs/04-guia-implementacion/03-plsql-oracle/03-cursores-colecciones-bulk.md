# PL/SQL 3 · Cursores, colecciones y operaciones masivas (BULK)

## 1. Cursores: recorrer varias filas

Un **cursor** es un puntero a un resultado. Hay tres maneras de usarlo, de la más verbosa a la
más cómoda.

### a) Explícito: OPEN / FETCH / CLOSE

```sql
DECLARE
  CURSOR c_productos IS
    SELECT sku, name, available FROM v_catalog WHERE category = 'Monitores';
  l_fila c_productos%ROWTYPE;
BEGIN
  OPEN c_productos;
  LOOP
    FETCH c_productos INTO l_fila;
    EXIT WHEN c_productos%NOTFOUND;
    DBMS_OUTPUT.PUT_LINE(l_fila.sku || ' -> ' || l_fila.available);
  END LOOP;
  CLOSE c_productos;
END;
/
```

Control total, pero fácil olvidar el `CLOSE` (fuga de cursores: `ORA-01000: maximum open cursors exceeded`).

### b) Cursor FOR LOOP ✅ (el que usarás el 90 % del tiempo)

```sql
BEGIN
  FOR p IN (SELECT sku, name, available FROM v_catalog WHERE category = 'Monitores') LOOP
    DBMS_OUTPUT.PUT_LINE(p.sku || ' -> ' || p.available);
  END LOOP;
END;
/
```

Abre, recorre, cierra y declara el registro `p` **solo**. Además Oracle lo optimiza internamente
trayendo las filas de 100 en 100. Así está escrito el bucle de `create_order`:

```sql
FOR item IN (
  SELECT jt.sku, jt.quantity, jt.unit_price
    FROM JSON_TABLE(p_items_json, '$[*]' COLUMNS (...)) jt
) LOOP
  INSERT INTO order_items (order_id, sku, quantity, unit_price)
  VALUES (l_order_id, item.sku, item.quantity, item.unit_price);
END LOOP;
```

### c) Cursores con parámetros

```sql
DECLARE
  CURSOR c_por_categoria (p_cat VARCHAR2) IS
    SELECT sku FROM products WHERE category = p_cat;
BEGIN
  FOR p IN c_por_categoria('Audio') LOOP
    DBMS_OUTPUT.PUT_LINE(p.sku);
  END LOOP;
END;
/
```

### d) `SYS_REFCURSOR`: un cursor que se **devuelve**

```sql
FUNCTION daily_sales (p_days IN NUMBER DEFAULT 7) RETURN SYS_REFCURSOR IS
  l_cursor SYS_REFCURSOR;
BEGIN
  OPEN l_cursor FOR
    SELECT TO_CHAR(TRUNC(created_at), 'YYYY-MM-DD') AS day, COUNT(*) AS orders, SUM(total) AS revenue
      FROM orders
     WHERE status = c_confirmed
       AND created_at >= TRUNC(SYSDATE) - (NVL(p_days, 7) - 1)
     GROUP BY TRUNC(created_at)
     ORDER BY TRUNC(created_at);
  RETURN l_cursor;              -- quien llama lo recorre (y lo cierra)
END daily_sales;
```

Es la forma de que un procedimiento **devuelva un conjunto de filas** a Java (llega como un
`ResultSet`; ver [capítulo 10](10-plsql-desde-java.md)). Pruébalo en SQL*Plus:

```sql
-- make sql-orders
VARIABLE rc REFCURSOR
EXEC :rc := pkg_orders.daily_sales(30);
PRINT rc
```

## 2. Colecciones: arreglos y listas en memoria

| Tipo | Declaración | Parecido a |
|---|---|---|
| **Tabla anidada** | `TYPE t IS TABLE OF x;` | `List<x>` (índice 1..n, se puede extender) |
| **Array asociativo** | `TYPE t IS TABLE OF x INDEX BY VARCHAR2(20);` | `Map<String, x>` (solo en PL/SQL) |
| VARRAY | `TYPE t IS VARRAY(10) OF x;` | Arreglo de tamaño máximo fijo |

Y el **registro** (`RECORD`), parecido a un record de Java:

```sql
TYPE t_line  IS RECORD (sku stock.sku%TYPE, quantity NUMBER);   -- de PKG_INVENTORY
TYPE t_lines IS TABLE OF t_line;
```

Ejemplo de array asociativo (un mapa):

```sql
DECLARE
  TYPE t_precios IS TABLE OF NUMBER INDEX BY VARCHAR2(20);
  l_precios t_precios;
  l_sku     VARCHAR2(20);
BEGIN
  l_precios('KB-001') := 1299;
  l_precios('MS-001') := 649;

  l_sku := l_precios.FIRST;            -- recorrer en orden de clave
  WHILE l_sku IS NOT NULL LOOP
    DBMS_OUTPUT.PUT_LINE(l_sku || ' = ' || l_precios(l_sku));
    l_sku := l_precios.NEXT(l_sku);
  END LOOP;

  DBMS_OUTPUT.PUT_LINE('¿Existe PAD-001? ' || CASE WHEN l_precios.EXISTS('PAD-001') THEN 'sí' ELSE 'no' END);
END;
/
```

Métodos útiles: `.COUNT`, `.FIRST`, `.LAST`, `.NEXT(i)`, `.EXISTS(i)`, `.EXTEND`, `.DELETE`.

## 3. BULK COLLECT y FORALL: menos cambios de contexto

Recuerda los dos motores ([capítulo 1](01-oracle-para-desarrolladores.md)). Un bucle con un
`INSERT` por vuelta hace **N cambios de contexto**. Las operaciones masivas hacen **uno**.

### `BULK COLLECT`: muchas filas → colección, en un viaje

De `PKG_INVENTORY.parse_items`:

```sql
SELECT jt.sku, SUM(jt.quantity)
  BULK COLLECT INTO l_lines            -- todas las filas a la colección de una vez
  FROM JSON_TABLE(p_items_json, '$[*]'
         COLUMNS (sku      VARCHAR2(20) PATH '$.sku',
                  quantity NUMBER       PATH '$.quantity')) jt
 GROUP BY jt.sku
 ORDER BY jt.sku;
```

- A diferencia de `SELECT INTO`, **0 filas no es error**: la colección queda vacía (`COUNT = 0`).
- Para millones de filas usa `FETCH cursor BULK COLLECT INTO col LIMIT 1000` en un bucle, para
  no agotar la memoria.

### `FORALL`: colección → muchas sentencias DML, en un viaje

```sql
FORALL i IN 1 .. l_lines.COUNT
  INSERT INTO reservation_lines (order_id, sku, quantity)
  VALUES (p_order_id, l_lines(i).sku, l_lines(i).quantity);
```

⚠️ `FORALL` **no es un bucle**: lleva **una sola** sentencia DML, sin `LOOP`/`END LOOP`.

🧪 **Compruébalo: mide la diferencia.**

```sql
-- make sql-inventory
CREATE TABLE t_bulk (n NUMBER);

SET TIMING ON
DECLARE
  TYPE t_nums IS TABLE OF NUMBER;
  l t_nums := t_nums();
BEGIN
  l.EXTEND(100000);
  FOR i IN 1 .. l.COUNT LOOP l(i) := i; END LOOP;

  FOR i IN 1 .. l.COUNT LOOP              -- fila por fila
    INSERT INTO t_bulk VALUES (l(i));
  END LOOP;
  ROLLBACK;
END;
/

DECLARE
  TYPE t_nums IS TABLE OF NUMBER;
  l t_nums := t_nums();
BEGIN
  l.EXTEND(100000);
  FOR i IN 1 .. l.COUNT LOOP l(i) := i; END LOOP;

  FORALL i IN 1 .. l.COUNT                -- masivo
    INSERT INTO t_bulk VALUES (l(i));
  ROLLBACK;
END;
/
SET TIMING OFF
DROP TABLE t_bulk PURGE;
```

En nuestra prueba: **2.15 s** fila por fila contra **0.05 s** con `FORALL`, unas 40 veces más rápido.

### ¿Y por qué `RESERVE_STOCK` no usa FORALL para el UPDATE de stock?

Porque **cada línea necesita una decisión** (¿alcanza?) después de bloquear su fila. El bucle
`FOR i IN 1 .. l_lines.COUNT` hace `SELECT … FOR UPDATE` + validación + `UPDATE` por producto.
Las líneas de reserva, en cambio, se insertan al final, todas juntas, con `FORALL`.

## Para recordar

- 💡 Cursor FOR LOOP para recorrer; `SYS_REFCURSOR` para devolver filas a Java.
- 💡 `RECORD` = fila; `TABLE OF` = lista; `INDEX BY` = mapa.
- 💡 `BULK COLLECT` (lectura) y `FORALL` (escritura) reducen cambios de contexto.
- 💡 `BULK COLLECT` con 0 filas no falla; `SELECT INTO` sí.

---

⬅️ [Bloques, variables y control](02-bloques-variables-control.md) · ➡️ [Excepciones](04-excepciones.md)
