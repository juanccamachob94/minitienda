# PL/SQL 5 · Procedimientos, funciones y paquetes

## Procedimiento vs función

| | Procedimiento | Función |
|---|---|---|
| Devuelve | Nada (pero puede tener parámetros `OUT`) | Un valor con `RETURN` |
| Se invoca | Como sentencia: `pkg.restock('KB-001', 5);` | En una expresión: `l_id := pkg.create_order(...)` |
| Desde SQL | No | Sí, si no modifica datos (`SELECT mi_funcion(x) FROM dual`) |
| En el proyecto | `RESERVE_STOCK` (3 salidas), `RESTOCK` | `CREATE_ORDER` (id), `CHANGE_STATUS` (1/0), `DAILY_SALES` (cursor) |

### Modos de parámetro

| Modo | Significado |
|---|---|
| `IN` (por defecto) | Solo lectura dentro del subprograma |
| `OUT` | Se escribe dentro; el valor vuelve a quien llama (empieza en NULL) |
| `IN OUT` | Entra con valor, puede modificarse y vuelve |

```sql
PROCEDURE reserve_stock (
  p_order_id   IN  NUMBER,
  p_items_json IN  CLOB,
  o_status     OUT VARCHAR2,
  o_reason     OUT VARCHAR2,
  o_replayed   OUT NUMBER
);
```

Sin longitud en los tipos de parámetro (`VARCHAR2`, no `VARCHAR2(10)`): la toma del argumento.

Valores por defecto: `p_days IN NUMBER DEFAULT 7` permite llamar `daily_sales()` sin argumentos.

## Paquetes: spec y body

Un **paquete** agrupa tipos, constantes, procedimientos y funciones relacionados. Tiene dos partes
que se compilan por separado:

```mermaid
flowchart LR
    subgraph SPEC["SPEC (pública) = interfaz Java"]
        A["c_reserved, c_rejected<br/>c_err_invalid_input<br/>reserve_stock(...)<br/>restock(...)"]
    end
    subgraph BODY["BODY (privada) = clase que la implementa"]
        B["TYPE t_line, t_lines<br/>e_reject<br/>parse_items(...)<br/>implementación de reserve_stock<br/>implementación de restock"]
    end
    SPEC --- BODY
```

```sql
CREATE OR REPLACE PACKAGE pkg_inventory AS
  c_reserved CONSTANT VARCHAR2(10) := 'RESERVED';
  c_err_invalid_input CONSTANT PLS_INTEGER := -20101;

  PROCEDURE reserve_stock (...);
  PROCEDURE restock (p_sku IN VARCHAR2, p_quantity IN NUMBER);
END pkg_inventory;
/

CREATE OR REPLACE PACKAGE BODY pkg_inventory AS
  TYPE t_line IS RECORD (...);              -- privado
  e_reject EXCEPTION;                       -- privado
  FUNCTION parse_items (...) RETURN t_lines IS ... END;   -- privado

  PROCEDURE reserve_stock (...) IS ... END reserve_stock;
  PROCEDURE restock (...) IS ... END restock;
END pkg_inventory;
/
```

### Por qué paquetes y no procedimientos sueltos

1. **Encapsulamiento**: lo privado (como `parse_items`) nadie lo puede llamar ni depender de ello.
2. **Contrato estable**: si cambias solo el **body**, los objetos que dependen del paquete **no se
   invalidan**. Si cambias la **spec**, sí.
3. **Organización**: `pkg_orders.create_order` se lee como `OrderService.create`.
4. **Estado de sesión**: las variables globales del paquete viven mientras dure la sesión (úsalo
   con cuidado: con un pool de conexiones, la "sesión" la comparten peticiones distintas).
5. **Rendimiento**: al primer uso se carga todo el paquete en memoria.

### Orden de declaración en el body

PL/SQL compila de arriba abajo: un subprograma privado debe estar **declarado antes** de usarse.
Por eso `now_iso`, `new_event_id`, `enqueue` y `order_created_payload` están al principio del body
de `PKG_ORDERS`.

### La trampa de las funciones privadas en SQL

```sql
-- ❌ PLS-00231: function 'NEW_EVENT_ID' may not be used in SQL
SELECT JSON_OBJECT('eventId' VALUE new_event_id(), ...) INTO l_payload FROM orders ...;

-- ✅ primero a una variable, luego la variable en el SQL
l_event_id VARCHAR2(32) := new_event_id();
SELECT JSON_OBJECT('eventId' VALUE l_event_id, ...) INTO l_payload FROM orders ...;
```

El motor SQL solo puede llamar a funciones **públicas** (en la spec) o independientes. Las
privadas viven solo en el motor PL/SQL.

## Invocar

```sql
-- Desde un bloque
DECLARE
  l_status VARCHAR2(10); l_reason VARCHAR2(400); l_replayed NUMBER;
BEGIN
  pkg_inventory.reserve_stock(9001, '[{"sku":"PAD-001","quantity":1}]', l_status, l_reason, l_replayed);
  DBMS_OUTPUT.PUT_LINE(l_status || ' ' || l_reason || ' replayed=' || l_replayed);
  ROLLBACK;
END;
/

-- Notación por nombre (más legible, el orden no importa)
BEGIN
  pkg_inventory.restock(p_quantity => 5, p_sku => 'PAD-001');
  ROLLBACK;
END;
/

-- EXEC: atajo de SQL*Plus para BEGIN ... END;
EXEC pkg_inventory.restock('PAD-001', 1);
ROLLBACK;
```

## Compilar y depurar

```sql
SHOW ERRORS PACKAGE BODY pkg_orders        -- errores de la última compilación
SELECT line, position, text FROM user_errors WHERE name = 'PKG_ORDERS' ORDER BY sequence;

SELECT object_name, object_type, status FROM user_objects WHERE object_type LIKE 'PACKAGE%';

ALTER PACKAGE pkg_orders COMPILE BODY;     -- recompilar
```

⚠️ Un paquete con errores se guarda igualmente, pero en estado **INVALID**. Quien lo llame
recibirá `ORA-04063: package body has errors`. Flyway sí detecta el error al migrar.

### Dependencias y el error ORA-04068

Si recompilas un paquete mientras una sesión lo usa (con el pool de Spring, siempre hay sesiones),
la siguiente llamada falla con `ORA-04068: existing state of packages has been discarded`.
Ocurre la primera vez tras un despliegue; un reintento funciona. Paquetes **sin variables
globales** (como los nuestros) lo sufren mucho menos.

## Privilegios: definer vs invoker

Por defecto un paquete se ejecuta con los permisos de **su dueño** (`AUTHID DEFINER`). Así puedes
dar a otro usuario `GRANT EXECUTE ON pkg_orders TO app_user` sin darle acceso a las tablas: solo
podrá hacer lo que el paquete permite. Es una forma de **API segura** sobre los datos.

## Para recordar

- 💡 Función si devuelves un valor; procedimiento si no (o si son varios OUT).
- 💡 Paquete = spec pública + body privado. Cambiar solo el body no invalida a nadie.
- 💡 Las funciones privadas no se pueden usar dentro de SQL.
- 💡 `SHOW ERRORS` / `USER_ERRORS` cuando algo no compila.

---

⬅️ [Excepciones](04-excepciones.md) · ➡️ [Triggers, vistas e identity](06-triggers-vistas-identity.md)
