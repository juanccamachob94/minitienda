# PL/SQL 2 · Bloques, variables y control de flujo

> Ejecuta cada ejemplo en `make sql-inventory` tras `SET SERVEROUTPUT ON`.

## El bloque: la unidad de PL/SQL

```sql
DECLARE                      -- opcional: variables, tipos, cursores
  l_mensaje VARCHAR2(50) := 'Hola PL/SQL';
BEGIN                        -- obligatorio: el código
  DBMS_OUTPUT.PUT_LINE(l_mensaje);
EXCEPTION                    -- opcional: manejo de errores
  WHEN OTHERS THEN
    DBMS_OUTPUT.PUT_LINE('Error: ' || SQLERRM);
END;
/
```

- Un bloque sin nombre es un **bloque anónimo**: se ejecuta y desaparece. Perfecto para probar.
- La `/` final le dice a SQL*Plus "ejecuta el bloque".
- Los bloques se pueden **anidar**: un `BEGIN … EXCEPTION … END;` dentro de otro es la forma de
  manejar un error localmente y continuar (lo usamos en `RESERVE_STOCK`).

## Variables y tipos

```sql
DECLARE
  l_cantidad   NUMBER(10)    := 0;
  l_precio     NUMBER(10,2);                       -- sin valor: NULL
  l_sku        VARCHAR2(20)  := 'KB-001';
  l_ahora      TIMESTAMP     := SYSTIMESTAMP;
  l_activo     BOOLEAN       := TRUE;              -- BOOLEAN existe en PL/SQL desde siempre
  c_maximo     CONSTANT PLS_INTEGER := 100;        -- constante
  l_contador   PLS_INTEGER   := 0;                 -- entero rápido para contadores
BEGIN
  NULL;                                            -- NULL; es la instrucción "no hacer nada"
END;
/
```

Convenciones del proyecto: `l_` variable local, `p_` parámetro, `o_` parámetro OUT, `c_`
constante, `t_` tipo, `e_` excepción. No son obligatorias, pero evitan el error clásico de llamar
a una variable igual que una columna (`WHERE sku = sku` ¡es siempre verdadero!).

### `%TYPE` y `%ROWTYPE`: tipos anclados a la tabla

```sql
DECLARE
  l_available stock.available%TYPE;      -- mismo tipo que la columna
  l_fila      products%ROWTYPE;          -- un registro con todas las columnas de la tabla
BEGIN
  SELECT * INTO l_fila FROM products WHERE sku = 'KB-001';
  DBMS_OUTPUT.PUT_LINE(l_fila.name || ' cuesta ' || l_fila.price);
END;
/
```

Si mañana `available` pasa a `NUMBER(12)`, el código se adapta solo al recompilar.

## `SELECT … INTO`: una fila a variables

```sql
DECLARE
  l_name  products.name%TYPE;
  l_price products.price%TYPE;
BEGIN
  SELECT name, price
    INTO l_name, l_price
    FROM products
   WHERE sku = 'MON-32';
  DBMS_OUTPUT.PUT_LINE(l_name || ': $' || TO_CHAR(l_price, 'FM999,990.00'));
END;
/
```

⚠️ `SELECT INTO` exige **exactamente una fila**:

| Filas | Resultado |
|---|---|
| 0 | Excepción `NO_DATA_FOUND` |
| 1 | ✅ |
| > 1 | Excepción `TOO_MANY_ROWS` |

Esto, que parece una molestia, es una **ventaja**: es una aserción gratis. En `RESERVE_STOCK`
usamos `NO_DATA_FOUND` para detectar "el producto no existe".

## Control de flujo

```sql
DECLARE
  l_available NUMBER := 3;
  l_pedido    NUMBER := 5;
BEGIN
  -- IF / ELSIF / ELSE  (¡ELSIF, sin E!)
  IF l_available >= l_pedido THEN
    DBMS_OUTPUT.PUT_LINE('Alcanza');
  ELSIF l_available > 0 THEN
    DBMS_OUTPUT.PUT_LINE('Alcanza parcialmente');
  ELSE
    DBMS_OUTPUT.PUT_LINE('Agotado');
  END IF;

  -- CASE como expresión
  DBMS_OUTPUT.PUT_LINE(CASE WHEN l_available = 0 THEN 'OUT' WHEN l_available <= 5 THEN 'LOW' ELSE 'IN' END);
END;
/
```

### Bucles

```sql
BEGIN
  -- FOR numérico: la variable se declara sola y no se puede asignar
  FOR i IN 1 .. 3 LOOP
    DBMS_OUTPUT.PUT_LINE('Vuelta ' || i);
  END LOOP;

  -- REVERSE
  FOR i IN REVERSE 1 .. 3 LOOP
    DBMS_OUTPUT.PUT_LINE('Cuenta atrás ' || i);
  END LOOP;
END;
/

DECLARE
  l_n PLS_INTEGER := 0;
BEGIN
  -- WHILE
  WHILE l_n < 3 LOOP
    l_n := l_n + 1;
  END LOOP;

  -- LOOP básico con EXIT WHEN
  LOOP
    l_n := l_n - 1;
    EXIT WHEN l_n = 0;
  END LOOP;
  DBMS_OUTPUT.PUT_LINE('Fin: ' || l_n);
END;
/
```

El bucle más usado de todos, `FOR fila IN (SELECT ...) LOOP`, está en el [capítulo 3](03-cursores-colecciones-bulk.md).

## `NULL` en PL/SQL: lógica de tres valores

```sql
DECLARE
  l_x NUMBER;            -- NULL
BEGIN
  IF l_x = 1 THEN DBMS_OUTPUT.PUT_LINE('igual');
  ELSIF NOT (l_x = 1) THEN DBMS_OUTPUT.PUT_LINE('distinto');
  ELSE DBMS_OUTPUT.PUT_LINE('¡ninguno de los dos! NULL = 1 es desconocido');
  END IF;

  DBMS_OUTPUT.PUT_LINE(NVL(l_x, 0));          -- NVL: valor por defecto si es NULL
  DBMS_OUTPUT.PUT_LINE(COALESCE(l_x, NULL, 7)); -- primer no nulo
END;
/
```

Por eso en `create_order` la validación es `item.quantity IS NULL OR item.quantity <= 0`: sin el
`IS NULL`, una cantidad ausente pasaría el filtro.

## SQL dentro de PL/SQL

Puedes escribir `INSERT`, `UPDATE`, `DELETE`, `MERGE` directamente, usando variables:

```sql
DECLARE
  l_sku VARCHAR2(20) := 'KB-001';
BEGIN
  UPDATE stock SET available = available + 0 WHERE sku = l_sku;
  DBMS_OUTPUT.PUT_LINE('Filas afectadas: ' || SQL%ROWCOUNT);
  ROLLBACK;            -- es una prueba: deshacemos
END;
/
```

| Atributo implícito | Significado tras la última sentencia SQL |
|---|---|
| `SQL%ROWCOUNT` | Filas afectadas |
| `SQL%FOUND` / `SQL%NOTFOUND` | Si afectó alguna / ninguna |

`RESTOCK` usa `SQL%ROWCOUNT = 0` para decir "el producto no existe".

## Para recordar

- 💡 `DECLARE / BEGIN / EXCEPTION / END;` + `/`.
- 💡 `%TYPE` y `%ROWTYPE` en lugar de tipos fijos.
- 💡 `SELECT INTO` = exactamente una fila (`NO_DATA_FOUND`, `TOO_MANY_ROWS`).
- 💡 `ELSIF`; cuidado con `NULL` en comparaciones.
- 💡 `SQL%ROWCOUNT` tras un `UPDATE`/`DELETE`.

---

⬅️ [Oracle para desarrolladores](01-oracle-para-desarrolladores.md) · ➡️ [Cursores, colecciones y BULK](03-cursores-colecciones-bulk.md)
