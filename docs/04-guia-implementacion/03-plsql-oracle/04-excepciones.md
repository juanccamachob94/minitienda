# PL/SQL 4 · Excepciones

## Cómo funciona

Cuando ocurre un error, la ejecución **salta** a la sección `EXCEPTION` del bloque actual. Si no
hay un manejador que coincida, la excepción **sube** al bloque que lo contiene, y así hasta llegar
a quien llamó (Java).

```mermaid
flowchart TB
    A["Bloque interno<br/>SELECT ... INTO → NO_DATA_FOUND"] -->|"¿WHEN NO_DATA_FOUND?"| B{Sí}
    B -->|sí| C["Se maneja ahí y el bloque externo CONTINÚA"]
    A -->|no hay manejador| D["Sube al bloque externo"]
    D -->|tampoco| E["Sube a Java como SQLException"]
```

## 1. Excepciones predefinidas

| Nombre | Código | Cuándo |
|---|---|---|
| `NO_DATA_FOUND` | ORA-01403 | `SELECT INTO` sin filas |
| `TOO_MANY_ROWS` | ORA-01422 | `SELECT INTO` con más de una fila |
| `DUP_VAL_ON_INDEX` | ORA-00001 | Violación de PK o UNIQUE |
| `ZERO_DIVIDE` | ORA-01476 | División por cero |
| `VALUE_ERROR` | ORA-06502 | Conversión o tamaño inválido (texto en un `NUMBER`, cadena muy larga) |
| `INVALID_NUMBER` | ORA-01722 | Conversión de texto a número en SQL |
| `OTHERS` | — | Comodín: cualquier otra |

Funciones para inspeccionar el error: `SQLCODE` (número negativo), `SQLERRM` (mensaje),
`DBMS_UTILITY.FORMAT_ERROR_BACKTRACE` (línea donde ocurrió).

## 2. Manejar un error localmente: el bloque anidado

De `RESERVE_STOCK`: "si el producto no existe, no es un error técnico, es un rechazo":

```sql
BEGIN
  SELECT available
    INTO l_available
    FROM stock
   WHERE sku = l_lines(i).sku
     FOR UPDATE;
EXCEPTION
  WHEN NO_DATA_FOUND THEN
    o_reason := 'El producto ' || l_lines(i).sku || ' no existe';
    RAISE e_reject;                 -- convertimos el error en una decisión de negocio
END;
```

El bloque anidado limita el alcance del manejador a **esa** sentencia. Si pusieras
`WHEN NO_DATA_FOUND` en el bloque principal, no sabrías cuál `SELECT INTO` falló.

## 3. Excepciones propias

```sql
e_reject EXCEPTION;          -- declaración (en el body del paquete: privada)
...
RAISE e_reject;              -- lanzarla
...
EXCEPTION
  WHEN e_reject THEN ...     -- atraparla
```

Sirven como un `goto` estructurado hacia el manejador: en cuanto una línea no alcanza, salimos
del bucle y vamos directo a "registrar el rechazo".

## 4. `RAISE_APPLICATION_ERROR`: errores de negocio para quien llama

```sql
RAISE_APPLICATION_ERROR(-20001, 'El pedido repite un SKU');
```

- Códigos de **-20000 a -20999**: Oracle los reserva para las aplicaciones.
- El cliente recibe `ORA-20001: El pedido repite un SKU`. En Java, `SQLException.getErrorCode()`
  devuelve `20001` (positivo).
- En el proyecto, los códigos son **constantes del paquete** (`c_err_invalid_order`), así que la
  spec documenta qué errores puede lanzar, como un `throws` en Java.

| Usa… | Cuando… |
|---|---|
| `RAISE_APPLICATION_ERROR` | Quien llama debe enterarse, con un código y mensaje que entienda |
| `RAISE mi_excepcion` | Es un salto interno dentro de tu propio código |
| `RAISE;` (sin nombre) | Dentro de un manejador: re-lanza **la misma** excepción |

### Asociar un código a un nombre: `PRAGMA EXCEPTION_INIT`

```sql
DECLARE
  e_fk_violada EXCEPTION;
  PRAGMA EXCEPTION_INIT(e_fk_violada, -2291);    -- ORA-02291: integrity constraint violated - parent key not found
BEGIN
  INSERT INTO stock (sku, available) VALUES ('NO-EXISTE', 1);
EXCEPTION
  WHEN e_fk_violada THEN
    DBMS_OUTPUT.PUT_LINE('El producto no existe en el catálogo');
END;
/
```

## 5. La traducción de errores en `CREATE_ORDER`

```sql
EXCEPTION
  -- Violó uq_items_order_sku: el mismo SKU vino dos veces.
  WHEN DUP_VAL_ON_INDEX THEN
    ROLLBACK TO sp_create_order;
    RAISE_APPLICATION_ERROR(c_err_invalid_order, 'El pedido repite un SKU');

  -- Cualquier otro error: deshacer y RE-LANZAR la misma excepción.
  WHEN OTHERS THEN
    ROLLBACK TO sp_create_order;
    RAISE;
END create_order;
```

1. Un error técnico (`ORA-00001`, que menciona el nombre de una restricción) se **traduce** a un
   error de negocio comprensible.
2. `ROLLBACK TO` deshace lo hecho por la función (ver por qué en
   [capítulo 8](08-transacciones-y-bloqueos.md)).
3. `WHEN OTHERS … RAISE;` limpia y **deja pasar** el error original.

## ⚠️ El antipatrón número uno de PL/SQL

```sql
EXCEPTION
  WHEN OTHERS THEN
    NULL;          -- 💀 "si algo falla, no pasa nada"
END;
```

Esto **se traga** cualquier error: datos a medias, bugs invisibles. El compilador incluso avisa
(`PLW-06009`). Regla: `WHEN OTHERS` solo si **registras y re-lanzas** (`RAISE;`).

## 🧪 Compruébalo

```sql
-- make sql-orders
SET SERVEROUTPUT ON
DECLARE
  l_id NUMBER;
BEGIN
  l_id := pkg_orders.create_order('ana@test.com',
           '[{"sku":"KB-001","quantity":1,"unitPrice":10},{"sku":"KB-001","quantity":2,"unitPrice":10}]');
EXCEPTION
  WHEN OTHERS THEN
    DBMS_OUTPUT.PUT_LINE('SQLCODE=' || SQLCODE || ' SQLERRM=' || SQLERRM);
END;
/
-- SQLCODE=-20001 SQLERRM=ORA-20001: El pedido repite un SKU

SELECT COUNT(*) FROM orders WHERE customer_email = 'ana@test.com' AND total = 0;   -- 0: no quedó basura
```

Prueba también un email inválido (`'ana'`) y una lista vacía (`'[]'`).

## Para recordar

- 💡 Bloque anidado para manejar un error de **una** sentencia.
- 💡 `RAISE_APPLICATION_ERROR(-20xxx, msg)` para quien llama; códigos como constantes en la spec.
- 💡 `WHEN OTHERS` siempre con `RAISE;` al final. Nunca `THEN NULL`.

---

⬅️ [Cursores, colecciones y BULK](03-cursores-colecciones-bulk.md) · ➡️ [Procedimientos, funciones y paquetes](05-procedimientos-funciones-paquetes.md)
