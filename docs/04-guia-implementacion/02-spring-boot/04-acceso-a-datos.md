# Spring Boot 4 · Acceso a datos con JDBC moderno: DataSource, JdbcClient, SimpleJdbcCall y transacciones

inventory-service usa **JDBC directo** (sin JPA) a propósito: para consultas simples y llamadas a
PL/SQL es la opción más transparente. order-service usa JPA ([siguiente capítulo](05-jpa.md)) para
que compares ambos estilos.

## Las piezas

```mermaid
flowchart LR
    APP[Tu código] --> JC[JdbcClient]
    APP --> SJC[SimpleJdbcCall]
    JC --> DS["DataSource<br/>(HikariCP: pool de conexiones)"]
    SJC --> DS
    DS --> DRV[Driver ojdbc17] --> ORA[(Oracle)]
    TX["@Transactional<br/>(DataSourceTransactionManager)"] -. "misma conexión" .-> DS
```

| Pieza | Qué es | Quién la crea |
|---|---|---|
| `DataSource` | Fábrica de conexiones. Spring Boot usa **HikariCP**, un *pool*: abre N conexiones al arrancar y las presta | Autoconfiguración a partir de `spring.datasource.*` |
| `JdbcClient` | API fluida para SQL (Spring 6.1+). Sustituye en la práctica a `JdbcTemplate` | Autoconfiguración |
| `SimpleJdbcCall` | Llama procedimientos y funciones almacenados | Tú, en el constructor del repositorio |
| `PlatformTransactionManager` | Abre/confirma/revierte transacciones | Autoconfiguración |

### ¿Por qué un pool?

Abrir una conexión a Oracle cuesta decenas de milisegundos (red, autenticación, sesión). Un pool
las abre una vez y las **reutiliza**. `maximum-pool-size: 5` significa: como mucho 5 operaciones
de base simultáneas; la sexta espera. Pocas conexiones bien usadas rinden más que muchas.

## Paso 1 · Consultas con `JdbcClient`

```java
@Repository
public class ProductRepository {

    private static final String SELECT_CATALOG = """
            SELECT sku, name, description, category, price, available, reserved
              FROM v_catalog
            """;

    private final JdbcClient jdbc;

    public List<Product> findAll() {
        return jdbc.sql(SELECT_CATALOG + " ORDER BY category, name")
                .query(Product.class)       // mapea columnas -> componentes del record
                .list();
    }

    public List<Product> findBySkus(Collection<String> skus) {
        return jdbc.sql(SELECT_CATALOG + " WHERE sku IN (:skus) ORDER BY sku")
                .param("skus", skus)        // una colección se expande a IN (?, ?, ?)
                .query(Product.class)
                .list();
    }

    public Optional<Product> findBySku(String sku) {
        return jdbc.sql(SELECT_CATALOG + " WHERE sku = :sku")
                .param("sku", sku)
                .query(Product.class)
                .optional();                // 0 filas -> Optional.empty()
    }
}
```

| Detalle | Por qué |
|---|---|
| Text blocks `"""` | SQL legible en varias líneas (Java 15+) |
| Parámetros con nombre `:sku` | Seguros contra **inyección SQL** (se envían aparte, nunca se concatenan) y legibles |
| `.query(Product.class)` | Mapeo automático por nombre: columna `AVAILABLE` → componente `available`. Sin código de mapeo |
| Terminales | `.list()`, `.single()` (exactamente 1, si no lanza excepción), `.optional()` |
| Leer de la **vista** `v_catalog` | Java no sabe que el catálogo son dos tablas: la base esconde el JOIN |

Para escribir:

```java
jdbc.sql("UPDATE outbox SET published_at = SYSTIMESTAMP WHERE id = :id")
    .param("id", message.id())
    .update();                              // devuelve las filas afectadas
```

⚠️ **Nunca** construyas SQL concatenando valores del usuario (`"WHERE sku = '" + sku + "'"`). Con
`sku = "x' OR '1'='1"` devolverías todo el catálogo. Siempre `:parámetros`.

## Paso 2 · Llamar a PL/SQL con `SimpleJdbcCall`

### Procedimiento con metadatos automáticos

```java
this.restockCall = new SimpleJdbcCall(dataSource)
        .withCatalogName("PKG_INVENTORY")   // en Oracle, "catalog" = paquete
        .withProcedureName("RESTOCK");

restockCall.execute(sku, quantity);         // parámetros en orden
```

Al primer uso, `SimpleJdbcCall` **consulta el diccionario de Oracle** para descubrir los parámetros
(nombres, tipos, IN/OUT). Cómodo, pero hace una consulta extra.

### Procedimiento con parámetros OUT

`StockReservationService` llama a `RESERVE_STOCK(p_order_id, p_items_json, o_status OUT, o_reason OUT, o_replayed OUT)`:

```java
Map<String, Object> out = reserveCall.execute(new MapSqlParameterSource()
        .addValue("P_ORDER_ID", orderId)
        .addValue("P_ITEMS_JSON", itemsJson));

String status   = (String) out.get("O_STATUS");
String reason   = (String) out.get("O_REASON");
boolean replayed = BigDecimal.ONE.equals(out.get("O_REPLAYED"));   // NUMBER llega como BigDecimal
```

Los OUT vuelven en un `Map` con claves **en mayúsculas** (así los guarda Oracle).

### Función con parámetros declarados a mano

```java
this.createOrder = new SimpleJdbcCall(dataSource)
        .withCatalogName("PKG_ORDERS")
        .withFunctionName("CREATE_ORDER")              // función, no procedimiento
        .withoutProcedureColumnMetaDataAccess()        // no consultes el diccionario
        .declareParameters(
                new SqlOutParameter("RETURN", Types.NUMERIC),   // ¡el retorno va PRIMERO!
                new SqlParameter("P_CUSTOMER_EMAIL", Types.VARCHAR),
                new SqlParameter("P_ITEMS_JSON", Types.CLOB));

BigDecimal id = createOrder.executeFunction(BigDecimal.class, params);
```

Declarar a mano es más explícito y evita la consulta de metadatos. En funciones, el **primer**
parámetro declarado se interpreta como valor de retorno.

Detalles en [PL/SQL 10 · PL/SQL desde Java](../03-plsql-oracle/10-plsql-desde-java.md).

## Paso 3 · Transacciones con `@Transactional`

```java
@Transactional
public long createOrder(String customerEmail, String itemsJson) { ... }
```

| Comportamiento | Regla |
|---|---|
| Inicio | Al entrar al método (vía proxy) se toma una conexión y se pone `autoCommit=false` |
| Fin normal | `COMMIT` |
| Excepción **no verificada** (`RuntimeException`) | `ROLLBACK` |
| Excepción **verificada** (`Exception`) | ⚠️ `COMMIT` (por defecto). Usa `rollbackFor = Exception.class` si la necesitas |
| Llamadas anidadas | Por defecto (`REQUIRED`) se **unen** a la transacción existente |
| `readOnly = true` | Pista de optimización (Hibernate no revisa cambios; el driver puede optimizar) |

### Sin `@Transactional`, ¿qué pasa?

Cada sentencia se confirma sola (*autocommit*). En una llamada a un procedimiento eso suele estar
bien porque el procedimiento es una sola sentencia. Pero en `restock`:

```java
@PostMapping("/{sku}/restock")
@Transactional
public Product restock(...) {
    products.restock(sku, request.quantity());   // UPDATE
    return get(sku);                              // SELECT: ve el cambio (misma transacción)
}
```

### Dónde poner la transacción: lo más corta posible

```java
public OrderResponse create(CreateOrderRequest request) {     // SIN @Transactional
    var catalog = inventory.findBySkus(skus);                  // HTTP: puede tardar
    long id = procedures.createOrder(email, itemsJson);        // @Transactional aquí dentro
    return get(id);                                            // otra transacción (readOnly)
}
```

Si `create` fuera `@Transactional`, la conexión quedaría ocupada **mientras esperamos la red**. Con
un pool de 5, cinco peticiones lentas bloquearían el servicio entero.

### ¿Y si PL/SQL hace COMMIT?

No lo hace. Los paquetes **no** confirman: dejan la decisión a quien llama (Java). Así, la creación
del pedido y la inserción en el outbox confirman o se revierten **juntas** (ver
[PL/SQL 8 · Transacciones](../03-plsql-oracle/08-transacciones-y-bloqueos.md)).

## Paso 4 · Traducción de excepciones

`@Repository` + Spring JDBC convierten `SQLException` (verificada, específica de cada base) en la
jerarquía **no verificada** `DataAccessException`:

| Excepción de Spring | Ejemplo |
|---|---|
| `DuplicateKeyException` | `ORA-00001` (PK/UNIQUE) |
| `DataIntegrityViolationException` | `ORA-02290` (CHECK), `ORA-02291` (FK) |
| `EmptyResultDataAccessException` | `.single()` sin filas |
| `UncategorizedSQLException` | Lo que no reconoce, por ejemplo nuestros `ORA-20001` |

Para los errores de negocio de PL/SQL hay que **buscar la `SQLException` original** y leer su código:

```java
static Optional<SQLException> sqlException(DataAccessException ex) {
    for (Throwable t = ex; t != null; t = t.getCause()) {   // recorre la cadena de causas
        if (t instanceof SQLException sql) {
            return Optional.of(sql);
        }
    }
    return Optional.empty();
}
```

⚠️ No uses `getMostSpecificCause()`: con ojdbc la causa más profunda es una
`OracleDatabaseException` interna, que **no** es `SQLException`. Por eso recorremos la cadena y
nos quedamos con la primera `SQLException`.

## 🧪 Compruébalo

1. Pon `logging.level.org.springframework.jdbc.core: DEBUG` y llama a `GET /api/products?sku=KB-001&sku=MS-001`.
   Verás el SQL con `IN (?, ?)`.
2. Llama a `POST /api/products/NOPE/restock` y observa en el log cómo `ORA-20102` se convierte en un 404.

## Para recordar

- 💡 `JdbcClient`: `sql()` → `param()` → `query(Clase)` → `list()/optional()/single()` o `update()`.
- 💡 Siempre parámetros con nombre, nunca concatenar.
- 💡 `SimpleJdbcCall` para PL/SQL; en funciones, el retorno se declara primero.
- 💡 Transacciones cortas: nunca esperes la red con una conexión tomada.
- 💡 `RuntimeException` revierte, `Exception` verificada confirma (por defecto).

---

⬅️ [API REST](03-api-rest.md) · ➡️ [JPA](05-jpa.md)
