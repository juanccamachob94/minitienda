# PL/SQL 10 · Llamar a PL/SQL desde Java (Spring)

## Las cuatro formas que usa el proyecto

| Caso | Ejemplo | Técnica |
|---|---|---|
| Procedimiento, solo IN | `PKG_INVENTORY.RESTOCK` | `SimpleJdbcCall` con metadatos automáticos |
| Procedimiento con OUT | `PKG_INVENTORY.RESERVE_STOCK` | `SimpleJdbcCall` → `Map` de salidas |
| Función que devuelve un escalar | `PKG_ORDERS.CREATE_ORDER` / `CHANGE_STATUS` | `withFunctionName` + parámetros declarados |
| Función que devuelve un cursor | `PKG_ORDERS.DAILY_SALES` | `SqlOutParameter(REF_CURSOR, RowMapper)` |

## 1. Procedimiento con parámetros OUT

```java
this.reserveCall = new SimpleJdbcCall(dataSource)
        .withCatalogName("PKG_INVENTORY")       // Oracle: catalog = paquete
        .withProcedureName("RESERVE_STOCK");

@Transactional
public ReservationResult reserve(OrderCreatedEvent event) {
    String itemsJson = jsonMapper.writeValueAsString(event.items());

    Map<String, Object> out = reserveCall.execute(new MapSqlParameterSource()
            .addValue("P_ORDER_ID", event.orderId())
            .addValue("P_ITEMS_JSON", itemsJson));

    return new ReservationResult(
            (String) out.get("O_STATUS"),
            (String) out.get("O_REASON"),
            BigDecimal.ONE.equals(out.get("O_REPLAYED")));
}
```

- Sin `declareParameters`, `SimpleJdbcCall` lee `ALL_ARGUMENTS` la primera vez para saber nombres,
  tipos y direcciones.
- Los nombres van **en mayúsculas**, como los guarda Oracle.
- `NUMBER` llega como `BigDecimal` (nunca compares con `==` ni con `Integer`).

## 2. Función: el valor de retorno se declara primero

```java
this.createOrder = new SimpleJdbcCall(dataSource)
        .withCatalogName("PKG_ORDERS")
        .withFunctionName("CREATE_ORDER")
        .withoutProcedureColumnMetaDataAccess()
        .declareParameters(
                new SqlOutParameter("RETURN", Types.NUMERIC),        // ← primero
                new SqlParameter("P_CUSTOMER_EMAIL", Types.VARCHAR),
                new SqlParameter("P_ITEMS_JSON", Types.CLOB));

BigDecimal id = createOrder.executeFunction(BigDecimal.class, new MapSqlParameterSource()
        .addValue("P_CUSTOMER_EMAIL", customerEmail)
        .addValue("P_ITEMS_JSON", itemsJson));
```

Por debajo, Spring genera `{? = call PKG_ORDERS.CREATE_ORDER(?, ?)}`.

`Types.CLOB` para el JSON: un `VARCHAR2` desde JDBC tiene límite (32 767 bytes en PL/SQL); el
`CLOB` no.

## 3. Función que devuelve un `SYS_REFCURSOR`

```java
this.dailySales = new SimpleJdbcCall(dataSource)
        .withCatalogName("PKG_ORDERS")
        .withFunctionName("DAILY_SALES")
        .withoutProcedureColumnMetaDataAccess()
        .declareParameters(
                new SqlOutParameter("RETURN", Types.REF_CURSOR, new DataClassRowMapper<>(DailySales.class)),
                new SqlParameter("P_DAYS", Types.NUMERIC));

@Transactional(readOnly = true)
@SuppressWarnings("unchecked")
public List<DailySales> dailySales(int days) {
    return (List<DailySales>) dailySales.execute(days).get("RETURN");
}
```

```java
public record DailySales(String day, int orders, BigDecimal revenue) { }
```

- El cursor llega como un `ResultSet`. Al darle un `RowMapper`, Spring lo recorre, mapea cada fila
  y **lo cierra**.
- `DataClassRowMapper` mapea por nombre de columna (`DAY` → `day`, `ORDERS` → `orders`) a records.
- `@Transactional(readOnly = true)`: el cursor se lee dentro de la misma conexión.

## 4. Traducir errores de negocio

```java
private RuntimeException translate(DataAccessException ex) {
    Optional<SQLException> sql = OracleErrors.sqlException(ex);     // recorre la cadena de causas
    if (sql.isEmpty()) {
        return ex;
    }
    String message = OracleErrors.businessMessage(sql.get());       // quita "ORA-20001: " y el stack PL/SQL
    return switch (sql.get().getErrorCode()) {                       // 20001, positivo
        case ORA_INVALID_ORDER -> new InvalidOrderException(message);
        case ORA_ORDER_NOT_FOUND -> new OrderNotFoundException(message);
        case ORA_INVALID_TRANSITION -> new InvalidStatusTransitionException(message);
        default -> ex;
    };
}
```

El mensaje de Oracle trae varias líneas:

```text
ORA-20001: El pedido repite un SKU
ORA-06512: at "ORDERS.PKG_ORDERS", line 151
ORA-06512: at line 1
```

`businessMessage` se queda con la primera línea y quita el prefijo → `El pedido repite un SKU`.

## 5. Sin Spring: JDBC puro (para entender qué pasa debajo)

```java
try (Connection c = dataSource.getConnection();
     CallableStatement cs = c.prepareCall("{call PKG_INVENTORY.RESERVE_STOCK(?, ?, ?, ?, ?)}")) {
    cs.setLong(1, 9001);
    cs.setString(2, "[{\"sku\":\"PAD-001\",\"quantity\":1}]");
    cs.registerOutParameter(3, Types.VARCHAR);
    cs.registerOutParameter(4, Types.VARCHAR);
    cs.registerOutParameter(5, Types.NUMERIC);
    cs.execute();
    String status = cs.getString(3);
}
```

`SimpleJdbcCall` hace esto por ti, más la gestión de la conexión transaccional y la traducción de
excepciones.

## Alternativas

| Opción | Cuándo |
|---|---|
| `JdbcClient` con un bloque: `jdbc.sql("BEGIN pkg.restock(:sku, :q); END;")` | Procedimientos sin OUT, rápido y legible |
| `StoredProcedure` (clase de Spring) | Encapsular una llamada en una clase reutilizable |
| JPA `@Procedure` / `StoredProcedureQuery` | Si ya usas JPA y el procedimiento es simple |
| `SELECT pkg.funcion(x) FROM dual` | Funciones sin efectos secundarios |

## ✅ Checklist de PL/SQL

- [ ] Sabes escribir un bloque con variables `%TYPE`, `IF`, `FOR` y `SELECT INTO`.
- [ ] Sabes recorrer filas con cursor FOR LOOP y devolverlas con `SYS_REFCURSOR`.
- [ ] Sabes cuándo usar `BULK COLLECT` y `FORALL`.
- [ ] Manejas excepciones sin tragártelas y usas `RAISE_APPLICATION_ERROR`.
- [ ] Sabes por qué un paquete tiene spec y body.
- [ ] Explicas por qué `FOR UPDATE` evita la sobreventa y cómo se evita un deadlock.
- [ ] Sabes usar `SAVEPOINT` y por qué el paquete no hace `COMMIT`.
- [ ] Lees y generas JSON con `JSON_TABLE` y `JSON_OBJECT`.
- [ ] Llamas a procedimientos y funciones desde Java y traduces sus errores.

---

⬅️ [Construir los esquemas](09-construir-los-esquemas.md) · ➡️ [Kafka: conceptos](../04-kafka/01-conceptos.md)
