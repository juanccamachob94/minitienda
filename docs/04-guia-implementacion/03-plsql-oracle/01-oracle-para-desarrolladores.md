# PL/SQL 1 · Oracle para quien ya sabe SQL

> Ya sabes SQL. Este capítulo cubre lo que **Oracle hace distinto** y lo que necesitas para
> trabajar cómodo antes de escribir PL/SQL.

## Conectarte

```bash
cd docker-dev
make sql-orders        # SQL*Plus como ORDERS
make sql-inventory     # SQL*Plus como INVENTORY
```

Desde un IDE (DBeaver, IntelliJ, SQL Developer, la extensión de VS Code de Oracle):

| Campo | Valor |
|---|---|
| Host / puerto | `localhost` / `1521` |
| Service name (¡no SID!) | `FREEPDB1` |
| Usuario / contraseña | `orders` / `orders_pwd` o `inventory` / `inventory_pwd` |
| URL JDBC | `jdbc:oracle:thin:@localhost:1521/FREEPDB1` |

### SQL*Plus en 1 minuto

```sql
SET LINESIZE 200 PAGESIZE 100      -- ancho y alto de página
SET SERVEROUTPUT ON                -- ¡imprescindible para ver DBMS_OUTPUT.PUT_LINE!
COLUMN name FORMAT A30             -- ancho de una columna de texto
DESC orders                        -- estructura de una tabla
/                                  -- re-ejecuta la última sentencia (o termina un bloque PL/SQL)
EXIT
```

## Diferencias con otras bases que te van a morder

| Tema | En Oracle |
|---|---|
| **Cadena vacía** | `''` **es `NULL`**. `WHERE name = ''` nunca devuelve nada. Usa `IS NULL` |
| `SELECT` sin tabla | Requiere `FROM dual` (antes de 23ai). `SELECT SYSDATE FROM dual` |
| Tipos de texto | `VARCHAR2` (no `VARCHAR`), longitud en bytes por defecto |
| Números | `NUMBER(p,s)` para todo: enteros y decimales exactos |
| Booleanos en tablas | Desde 23ai existe `BOOLEAN`; antes se usaba `NUMBER(1)` o `CHAR(1)` |
| Autoincremento | `GENERATED ALWAYS AS IDENTITY` (12c+) o secuencias |
| Límite de filas | `FETCH FIRST 10 ROWS ONLY` (12c+); el viejo `ROWNUM` tiene trampas |
| Fecha/hora actual | `SYSDATE` (DATE, al segundo), `SYSTIMESTAMP` (TIMESTAMP con fracciones y zona) |
| Concatenar | `\|\|` (y `NULL \|\| 'a' = 'a'`) |
| Identificadores | Se guardan en **MAYÚSCULAS** salvo que uses comillas dobles. `orders` = `ORDERS` |
| Transacciones | **No hay autocommit** en SQL*Plus: un `INSERT` no se ve desde otra sesión hasta `COMMIT`. Los DDL (`CREATE`, `ALTER`) sí hacen commit implícito |
| Lecturas | Nunca bloquean ni son bloqueadas (*multiversión*): ves la última versión confirmada |

🧪 **Compruébalo**:

```sql
SELECT CASE WHEN '' IS NULL THEN 'vacío es NULL' ELSE 'no' END AS prueba FROM dual;
SELECT 'Hola ' || NULL || 'mundo' AS concat FROM dual;
SELECT SYSTIMESTAMP, SYS_EXTRACT_UTC(SYSTIMESTAMP) AS utc FROM dual;
```

## El diccionario de datos: Oracle se describe a sí mismo

| Vista | Qué contiene |
|---|---|
| `USER_TABLES`, `USER_TAB_COLUMNS` | Tus tablas y columnas |
| `USER_CONSTRAINTS` | PK, FK, CHECK, UNIQUE (tipo `P`, `R`, `C`, `U`) |
| `USER_INDEXES` | Índices |
| `USER_OBJECTS` | Todo: tablas, vistas, paquetes, triggers… y su **estado** (`VALID`/`INVALID`) |
| `USER_SOURCE` | El código fuente de tus paquetes, procedimientos y triggers |
| `USER_ERRORS` | Errores de compilación de PL/SQL |
| `USER_ARGUMENTS` | Parámetros de procedimientos (lo que lee `SimpleJdbcCall`) |

Prefijos: `USER_` (lo tuyo), `ALL_` (lo que puedes ver), `DBA_` (todo; requiere privilegios).

```sql
SELECT object_name, object_type, status FROM user_objects ORDER BY object_type, object_name;
SELECT constraint_name, constraint_type, search_condition FROM user_constraints WHERE table_name = 'STOCK';
```

## Por qué PL/SQL

PL/SQL es el lenguaje procedural de Oracle: **SQL + variables + control de flujo + excepciones**,
ejecutándose **dentro** de la base. Ventajas (detalladas en [ADR-002](../../02-adr/ADR-002-oracle-y-logica-en-plsql.md)):

- Sin viajes de red entre cada sentencia.
- Reglas en un solo sitio, cualquiera sea el cliente.
- Integración perfecta con los tipos de SQL (`%TYPE`, `%ROWTYPE`).

```mermaid
flowchart LR
    subgraph Oracle
        PE["Motor PL/SQL<br/>(variables, IF, LOOP)"] <-->|"cambio de contexto"| SE["Motor SQL<br/>(SELECT, UPDATE)"]
    end
```

Hay **dos motores**. Cada vez que PL/SQL ejecuta SQL hay un *cambio de contexto*. Minimizarlos
(con `BULK COLLECT`, `FORALL` o haciendo el trabajo en un solo SQL) es la clave del rendimiento
([capítulo 3](03-cursores-colecciones-bulk.md)).

## Mapa de esta guía

| Capítulo | Concepto | Dónde aparece en MiniTienda |
|---|---|---|
| 2 | Bloques, variables, control | Todos los paquetes |
| 3 | Cursores, colecciones, BULK | `parse_items`, `FORALL`, `FOR item IN (...)` |
| 4 | Excepciones | `e_reject`, `RAISE_APPLICATION_ERROR`, `DUP_VAL_ON_INDEX` |
| 5 | Procedimientos, funciones, paquetes | `PKG_INVENTORY`, `PKG_ORDERS` |
| 6 | Triggers, vistas, identity, virtuales | `trg_stock_movements`, `v_catalog`, `line_total` |
| 7 | JSON | `JSON_TABLE`, `JSON_OBJECT`, `JSON_ARRAYAGG` |
| 8 | Transacciones y bloqueos | `SAVEPOINT`, `FOR UPDATE` |
| 9 | Construir los esquemas | Las migraciones, paso a paso |
| 10 | PL/SQL desde Java | `SimpleJdbcCall`, `REF CURSOR` |

---

⬅️ [Spring Boot: Dockerfile](../02-spring-boot/10-dockerfile.md) · ➡️ [Bloques, variables y control](02-bloques-variables-control.md)
