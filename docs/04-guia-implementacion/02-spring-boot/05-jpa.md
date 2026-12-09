# Spring Boot 5 · JPA con Spring Data (order-service)

## JPA, Hibernate y Spring Data: quién es quién

| Nombre | Qué es |
|---|---|
| **JPA** (Jakarta Persistence) | Una **especificación**: anotaciones (`@Entity`, `@Id`…) y la API `EntityManager` |
| **Hibernate** | La **implementación** de JPA más usada (Spring Boot 4 trae Hibernate 7) |
| **Spring Data JPA** | Genera **repositorios** a partir de interfaces, encima de JPA |

JPA es un **ORM** (*Object-Relational Mapping*): trabajas con objetos y él genera el SQL.

## Decisión del proyecto: JPA solo para leer

En order-service las **escrituras** pasan por PL/SQL (`PKG_ORDERS`), que concentra las reglas de
negocio ([ADR-002](../../02-adr/ADR-002-oracle-y-logica-en-plsql.md)). JPA se usa para **leer**
pedidos con sus líneas cómodamente. Por eso las entidades llevan `@Immutable`.

Es una arquitectura híbrida real y frecuente en empresas con Oracle: PL/SQL para la lógica
transaccional, ORM para consultas.

## Paso 1 · Las entidades

```java
@Entity
@Table(name = "ORDERS")
@Immutable                                     // Hibernate jamás generará UPDATE
public class OrderEntity {

    @Id
    private Long id;

    @Column(name = "CUSTOMER_EMAIL")
    private String customerEmail;

    @Enumerated(EnumType.STRING)               // guarda "PENDING", no el ordinal 0
    private OrderStatus status;

    private BigDecimal total;                  // sin @Column: columna TOTAL (mismo nombre)

    @Column(name = "CREATED_AT")
    private Instant createdAt;

    @OneToMany(mappedBy = "order")             // el lado "dueño" es OrderItemEntity.order
    @OrderBy("sku")
    private List<OrderItemEntity> items = new ArrayList<>();

    protected OrderEntity() { }                // JPA necesita un constructor sin argumentos

    // solo getters
}
```

```java
@Entity
@Table(name = "ORDER_ITEMS")
@Immutable
public class OrderItemEntity {
    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)         // no cargues el pedido hasta que se pida
    @JoinColumn(name = "ORDER_ID")             // la FK
    private OrderEntity order;

    @Column(name = "LINE_TOTAL", insertable = false, updatable = false)   // columna VIRTUAL
    private BigDecimal lineTotal;
    ...
}
```

| Decisión | Por qué |
|---|---|
| **No son records** | Hibernate necesita constructor sin argumentos, asignar campos por reflexión y crear *proxies* (subclases) para la carga perezosa. Los records son `final` e inmutables |
| `EnumType.STRING` | Con `ORDINAL` (por defecto), reordenar el enum corrompe los datos |
| `@ManyToOne(LAZY)` | Por defecto `@ManyToOne` es `EAGER`: cargaría el pedido de cada línea aunque no se use. Regla práctica: **todo LAZY** y cargar explícitamente lo necesario |
| `insertable/updatable = false` | Oracle rechaza escribir en una columna virtual |
| `Instant` | Un instante en UTC, sin ambigüedad de zona horaria |

### El ajuste de `Instant` con Hibernate 7

```yaml
spring.jpa.properties.hibernate:
  type.preferred_instant_jdbc_type: TIMESTAMP
  jdbc.time_zone: UTC
```

Hibernate 7 mapea `Instant` a `TIMESTAMP WITH TIME ZONE` por defecto. Nuestras columnas son
`TIMESTAMP` (guardan hora UTC), y Oracle responde `ORA-18716` al leerlas así. Estas propiedades le
dicen: "usa `TIMESTAMP` y trátalo como UTC". (Lo descubrimos en la práctica: está en
[problemas reales](../../05-practica/03-problemas-reales.md).)

## Paso 2 · El repositorio: solo una interfaz

```java
public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    @EntityGraph(attributePaths = "items")
    List<OrderEntity> findByCustomerEmailOrderByCreatedAtDesc(String customerEmail);

    @EntityGraph(attributePaths = "items")
    List<OrderEntity> findTop50ByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "items")
    Optional<OrderEntity> findWithItemsById(Long id);
}
```

Spring Data **genera la implementación** al arrancar. `JpaRepository` ya trae `findById`,
`findAll`, `save`, `count`, `deleteById`…

### Consultas derivadas del nombre

| Nombre del método | SQL generado (aprox.) |
|---|---|
| `findByCustomerEmail(e)` | `WHERE customer_email = ?` |
| `...OrderByCreatedAtDesc` | `ORDER BY created_at DESC` |
| `findTop50By...` | `FETCH FIRST 50 ROWS ONLY` |
| `findByStatusAndTotalGreaterThan(s, t)` | `WHERE status = ? AND total > ?` |
| `findWithItemsById(id)` | `WHERE id = ?` (`With...` es texto libre entre `find` y `By`) |
| `countByStatus(s)` | `SELECT COUNT(*) ... WHERE status = ?` |

Si el nombre no corresponde a una propiedad, la app **no arranca**: el error aparece temprano.
Para consultas complejas: `@Query("SELECT o FROM OrderEntity o WHERE ...")` (JPQL) o
`nativeQuery = true`.

## Paso 3 · El problema N + 1 y `@EntityGraph`

Sin `@EntityGraph`, listar 20 pedidos y leer sus líneas produce:

```sql
SELECT ... FROM orders WHERE customer_email = ?           -- 1 consulta
SELECT ... FROM order_items WHERE order_id = ?             -- + 1 por cada pedido (20)
```

**21 consultas** en lugar de una. Es el problema **N + 1**, el error de rendimiento más común con
ORMs. `@EntityGraph(attributePaths = "items")` le pide a Hibernate cargar las líneas **en la misma
consulta** con un `LEFT JOIN`.

🧪 **Compruébalo**: pon `spring.jpa.show-sql: true`, quita el `@EntityGraph` de
`findByCustomerEmailOrderByCreatedAtDesc` y llama a `GET /api/orders?customerEmail=ana@test.com`.
Cuenta las consultas en el log. Vuelve a ponerlo y compara.

(GraphQL tiene su propia versión del N + 1, resuelta con `@BatchMapping`:
[GraphQL 4](../05-graphql/04-n-mas-1-y-batchmapping.md).)

## Paso 4 · Entidad ≠ DTO

```java
public record OrderResponse(long id, String customerEmail, OrderStatus status, ..., List<Item> items) {

    public static OrderResponse from(OrderEntity order) {
        return new OrderResponse(order.getId(), ..., order.getItems().stream()
                .map(i -> new Item(i.getSku(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal()))
                .toList());
    }
}
```

¿Por qué no devolver la entidad directamente?

1. **Contrato estable**: renombrar una columna no rompe a los clientes.
2. **Carga perezosa**: Jackson intentaría leer relaciones LAZY fuera de la transacción →
   `LazyInitializationException`, o peor, ciclos infinitos (`order.items[0].order.items...`).
3. **Control**: decides exactamente qué se expone.

## Paso 5 · `open-in-view: false` y `ddl-auto: validate`

```yaml
spring:
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate
```

- **Open Session in View** (activado por defecto, con un WARN al arrancar) mantiene la sesión de
  Hibernate abierta durante toda la petición HTTP, lo que permite cargas perezosas "escondidas"
  en el controlador o al serializar. Apagarlo obliga a cargar todo dentro del servicio
  (`@Transactional(readOnly = true)` + `@EntityGraph`): el acceso a datos queda explícito.
- **`ddl-auto`**:

  | Valor | Efecto | Uso |
  |---|---|---|
  | `create`, `create-drop` | Borra y crea tablas | Prototipos |
  | `update` | Altera tablas "a ojo" | ❌ Nunca en serio |
  | `validate` | Comprueba que entidades y tablas coinciden; **falla al arrancar** si no | ✅ Con Flyway |
  | `none` | Nada | También válido con Flyway |

  El esquema es de Flyway; Hibernate solo verifica. Si mapeas una columna que no existe, la app no
  arranca y te dice cuál.

## Para recordar

- 💡 Entidades: clases (no records), constructor sin argumentos, relaciones **LAZY**, `EnumType.STRING`.
- 💡 Repositorios: interfaz + nombres de método = consulta.
- 💡 N + 1 → `@EntityGraph` (o `JOIN FETCH`).
- 💡 Nunca expongas entidades: conviértelas a DTOs dentro de la transacción.
- 💡 `open-in-view: false` y `ddl-auto: validate` con Flyway.

---

⬅️ [Acceso a datos](04-acceso-a-datos.md) · ➡️ [Flyway](06-flyway.md)
