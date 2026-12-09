# PL/SQL 8 · Transacciones, savepoints y bloqueos

Este es el capítulo que explica **por qué MiniTienda nunca sobrevende**.

## 1. Transacciones en Oracle

- Una transacción empieza con la **primera** sentencia DML y termina con `COMMIT` o `ROLLBACK`.
- No hay `BEGIN TRANSACTION`.
- Los DDL (`CREATE`, `ALTER`, `DROP`) hacen un **COMMIT implícito** antes y después. ⚠️ Un `CREATE
  TABLE` a mitad de un proceso confirma todo lo anterior.
- Si una **sentencia** falla, Oracle deshace **solo esa sentencia**, no la transacción. Lo demás
  sigue pendiente.

### ¿Quién hace COMMIT en MiniTienda? **Java.**

Ningún paquete hace `COMMIT`. La transacción la abre y cierra Spring (`@Transactional`):

```mermaid
sequenceDiagram
    participant S as Spring @Transactional
    participant P as PKG_ORDERS.CREATE_ORDER
    S->>S: conexión, autoCommit = false
    S->>P: create_order(...)
    P->>P: INSERT orders / order_items / outbox
    P-->>S: id
    S->>S: COMMIT (todo junto) o ROLLBACK (nada)
```

Si el paquete hiciera `COMMIT`, quien lo llama ya no podría combinarlo con otras operaciones en
una misma transacción, ni deshacerlo. **El que abre la transacción la cierra.**

(La excepción son las *transacciones autónomas*, `PRAGMA AUTONOMOUS_TRANSACTION`, usadas para
registrar logs que deben persistir aunque la transacción principal falle.)

## 2. SAVEPOINT: deshacer solo una parte

```sql
SAVEPOINT sp_before_reserve;
-- ... UPDATE stock de la línea 1, línea 2 ...
-- la línea 3 no alcanza:
ROLLBACK TO sp_before_reserve;     -- deshace líneas 1 y 2, la transacción sigue viva
INSERT INTO reservations (order_id, status, reason) VALUES (p_order_id, 'REJECTED', o_reason);
-- Spring hará COMMIT: queda guardado el RECHAZO, pero no los descuentos parciales
```

Es lo que hace a `RESERVE_STOCK` **todo o nada** sin dejar de registrar el rechazo.

### El SAVEPOINT de `CREATE_ORDER`: una lección aprendida

Oracle deshace automáticamente una **sentencia** fallida, pero **no** el trabajo de un
**subprograma** que falló. Imagina:

1. `create_order` inserta el pedido y 2 líneas.
2. La línea 3 viola el `UNIQUE` → excepción.
3. Un cliente atrapa la excepción y luego hace `COMMIT`.

Sin `SAVEPOINT`, ¡el pedido a medias quedaría guardado! Por eso:

```sql
SAVEPOINT sp_create_order;          -- primera instrucción
...
EXCEPTION
  WHEN DUP_VAL_ON_INDEX THEN
    ROLLBACK TO sp_create_order;     -- la función limpia lo suyo antes de propagar
    RAISE_APPLICATION_ERROR(c_err_invalid_order, 'El pedido repite un SKU');
  WHEN OTHERS THEN
    ROLLBACK TO sp_create_order;
    RAISE;
```

(Con Spring no pasaría, porque `@Transactional` hace rollback ante la excepción; pero un
subprograma bien escrito **no debe depender** de que quien lo llama se porte bien.)

## 3. Lecturas consistentes: nadie espera para leer

Oracle usa **multiversión** (MVCC): un `SELECT` ve los datos confirmados **al momento de empezar la
consulta**, aunque otra sesión los esté modificando. Lectores y escritores no se bloquean.

Eso es estupendo… y es exactamente lo que causa la sobreventa:

```mermaid
sequenceDiagram
    participant A as Pedido A (MON-32 x2)
    participant B as Pedido B (MON-32 x1)
    participant DB as stock MON-32 = 2
    A->>DB: SELECT available → 2
    B->>DB: SELECT available → 2  (lectura consistente, no espera)
    A->>DB: 2 >= 2 ✔ UPDATE available = 0 · COMMIT
    B->>DB: 2 >= 1 ✔ UPDATE available = available - 1 → -1 💥
```

(En este caso el `CHECK (available >= 0)` salvaría los datos: el `UPDATE` de B fallaría con
`ORA-02290`. Pero sería un error técnico en vez de un rechazo limpio con motivo, y si el `UPDATE`
asignara un valor calculado en Java, `SET available = 1`, ni siquiera el CHECK lo detectaría: se
perdería el descuento de A. El CHECK es la **última** defensa, no la estrategia.)

## 4. `SELECT … FOR UPDATE`: leer y bloquear

```sql
SELECT available
  INTO l_available
  FROM stock
 WHERE sku = l_lines(i).sku
   FOR UPDATE;                     -- bloquea la fila hasta COMMIT/ROLLBACK
```

```mermaid
sequenceDiagram
    participant A as Pedido A
    participant B as Pedido B
    participant DB as stock MON-32 = 2
    A->>DB: SELECT ... FOR UPDATE → 2 (A tiene el bloqueo)
    B->>DB: SELECT ... FOR UPDATE
    Note over B: espera...
    A->>DB: UPDATE available = 0 · COMMIT (libera)
    DB-->>B: 0 (lee el valor YA confirmado)
    B->>B: 0 < 1 → REJECTED ✔
```

| Variante | Comportamiento |
|---|---|
| `FOR UPDATE` | Espera lo que haga falta |
| `FOR UPDATE NOWAIT` | Si está bloqueada, error inmediato `ORA-00054` |
| `FOR UPDATE WAIT 5` | Espera hasta 5 s |
| `FOR UPDATE SKIP LOCKED` | Salta las filas bloqueadas (ideal para **colas de trabajo**, como un outbox con varias instancias) |

Los bloqueos en Oracle son **a nivel de fila**: bloquear `MON-32` no afecta a `KB-001`.

## 5. Deadlocks y cómo evitarlos

```mermaid
sequenceDiagram
    participant A as Pedido A (KB, MS)
    participant B as Pedido B (MS, KB)
    A->>A: bloquea KB
    B->>B: bloquea MS
    A->>B: quiere MS → espera a B
    B->>A: quiere KB → espera a A
    Note over A,B: ⛔ ciclo: ORA-00060 deadlock detected
```

Oracle detecta el ciclo y hace fallar una de las sentencias. La **prevención** es bloquear siempre
**en el mismo orden**: por eso `parse_items` hace `ORDER BY sku`. Con orden global, B intentaría
KB primero, esperaría a A, y no habría ciclo.

## 6. Mantener los bloqueos poco tiempo

Un bloqueo dura **hasta el fin de la transacción**. Por eso:

- La transacción de reserva solo contiene la reserva (nada de llamadas HTTP dentro).
- El listener publica en Kafka **después** del COMMIT (`reserve()` es `@Transactional`;
  `publishResult()` va fuera).

## 🧪 Compruébalo: dos sesiones

Abre **dos terminales** con `make sql-inventory`.

```sql
-- Terminal 1
SELECT available FROM stock WHERE sku = 'MON-27' FOR UPDATE;
-- (no hagas COMMIT todavía)
```

```sql
-- Terminal 2
SELECT available FROM stock WHERE sku = 'MON-27';               -- ✅ responde al instante (MVCC)
SELECT available FROM stock WHERE sku = 'MON-27' FOR UPDATE NOWAIT;  -- ❌ ORA-00054
SELECT available FROM stock WHERE sku = 'MON-27' FOR UPDATE;    -- ⏳ se queda esperando...
```

```sql
-- Terminal 1
ROLLBACK;            -- la Terminal 2 se desbloquea en ese instante
```

```sql
-- Terminal 2
ROLLBACK;
```

Variante: en la terminal 1 haz `UPDATE stock SET available = 999 WHERE sku = 'MON-27';` sin
commit, y en la 2 un `SELECT` normal: verás el valor viejo. Eso es lectura consistente.

## Para recordar

- 💡 Quien abre la transacción la cierra: los paquetes no hacen COMMIT.
- 💡 `SAVEPOINT` + `ROLLBACK TO` para "todo o nada" parcial.
- 💡 Leer no bloquea: para decidir según un valor y luego modificarlo, `FOR UPDATE`.
- 💡 Bloquear siempre en el mismo orden evita deadlocks.
- 💡 Transacciones cortas, sin red dentro.

---

⬅️ [JSON en Oracle](07-json-en-oracle.md) · ➡️ [Construir los esquemas](09-construir-los-esquemas.md)
