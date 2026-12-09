# GraphQL 3 · Spring for GraphQL: conectar el esquema con Java

## Dependencias y configuración

```xml
<artifactId>spring-boot-starter-graphql</artifactId>
<artifactId>spring-boot-starter-webmvc</artifactId>      <!-- transporte HTTP -->
<artifactId>spring-boot-starter-websocket</artifactId>   <!-- transporte WebSocket (subscriptions) -->
```

```yaml
spring:
  graphql:
    http:
      path: /graphql
    websocket:
      path: /graphql
    graphiql:
      enabled: true
    schema:
      printer:
        enabled: true
```

Spring for GraphQL es la integración oficial sobre **graphql-java** (el motor). Spring aporta el
transporte (HTTP, WebSocket), el registro de controladores por anotaciones, el manejo de errores y
las pruebas.

## Controladores GraphQL

```java
@Controller                                   // ¡no @RestController!
public class ProductGraphQlController {

    @QueryMapping                             // → Query.products
    public List<Product> products() {
        return inventory.findAll();
    }

    @QueryMapping                             // → Query.product(sku)
    public Product product(@Argument String sku) { ... }

    @MutationMapping                          // → Mutation.restock(sku, quantity)
    public Product restock(@Argument String sku, @Argument int quantity) {
        return inventory.restock(sku, quantity);
    }

    @SchemaMapping(typeName = "Product", field = "stockStatus")   // → Product.stockStatus
    public StockStatus stockStatus(Product product) { ... }
}
```

| Anotación | Conecta con | Nombre por defecto |
|---|---|---|
| `@QueryMapping` | Un campo de `Query` | El nombre del método |
| `@MutationMapping` | Un campo de `Mutation` | El nombre del método |
| `@SubscriptionMapping` | Un campo de `Subscription` | El nombre del método |
| `@SchemaMapping(typeName, field)` | Un campo de **cualquier** tipo | — |
| `@BatchMapping` | Un campo, resuelto en lote | Capítulo 4 |

### Argumentos

```java
@QueryMapping
public List<Order> orders(@Argument String customerEmail) { ... }   // por nombre de parámetro

@MutationMapping
public Order placeOrder(@Argument PlaceOrderInput input) { ... }     // input → record
```

```java
public record PlaceOrderInput(String customerEmail, List<Item> items) {
    public record Item(String sku, int quantity) { }
}
```

Spring convierte el `input` de GraphQL al record (incluidas listas anidadas). `ID` → `String` o
`long` según el tipo del parámetro.

⚠️ **Nulabilidad Java ↔ GraphQL**: `dailySales(days: Int = 7)` es **nullable** en el esquema (un
cliente puede enviar `days: null`). Con un `int` primitivo, ese `null` fallaría. Por eso:

```java
@QueryMapping
public List<DailySales> dailySales(@Argument Integer days) {
    return orders.dailySales(days != null ? days : 7);
}
```

Spring lo detecta al arrancar en el informe **GraphQL schema inspection** del log, que también
avisa de campos del esquema sin resolver.

### Campos resueltos "por propiedad"

Para `Order.status`, `Order.total`, `Product.name`… **no** hay ningún método: el resolver por
defecto busca en el objeto padre un getter, componente de record o campo con ese nombre. Solo
escribes resolvers para lo que **no** es una propiedad directa.

### `@SchemaMapping`: campos calculados

```java
@SchemaMapping(typeName = "Product", field = "stockStatus")
public StockStatus stockStatus(Product product) {           // el padre llega como parámetro
    if (product.available() == 0) return StockStatus.OUT_OF_STOCK;
    return product.available() < lowStockThreshold ? StockStatus.LOW_STOCK : StockStatus.IN_STOCK;
}
```

Solo se ejecuta si el cliente pide `stockStatus`. Un enum Java con los mismos nombres que el enum
GraphQL se convierte solo.

### `null` como respuesta válida

```java
@QueryMapping
public Product product(@Argument String sku) {
    try {
        return inventory.findBySku(sku);
    } catch (RemoteServiceException ex) {
        if (ex.status() == 404) {
            return null;                    // el esquema dice Product (sin !)
        }
        throw ex;
    }
}
```

## Las capas del gateway

```mermaid
flowchart LR
    G["@Controller GraphQL<br/>(resolvers)"] --> C["clients/*Client<br/>(RestClient)"] --> S["order / inventory /<br/>notification-service"]
    G -.errores.-> E[GraphQlErrorResolver]
```

Los records de `clients/` (`Product`, `Order`…) reflejan el JSON de los servicios. El esquema
GraphQL puede diferir: `stockStatus` existe solo en GraphQL; `reserved` existe solo en REST.

## Configuración vía `RuntimeWiringConfigurer` (avanzado)

Para escalares propios o *data fetchers* programáticos:

```java
@Bean
RuntimeWiringConfigurer scalars() {
    return wiring -> wiring.scalar(ExtendedScalars.DateTime);
}
```

## 🧪 Compruébalo

1. En GraphiQL: `query { product(sku: "NOPE") { name } }` → `{"data":{"product":null}}`, sin errores.
2. `query { products { name stockStatus } }` con `LTD-001` (agotado) → `OUT_OF_STOCK`.
3. Revisa el log de arranque del gateway: busca `GraphQL schema inspection`.

## Para recordar

- 💡 `@Controller` + `@QueryMapping`/`@MutationMapping`/`@SchemaMapping`.
- 💡 `@Argument` por nombre; inputs → records.
- 💡 Los campos con el mismo nombre que una propiedad se resuelven solos.
- 💡 Tipos Java nullable para argumentos nullable.

---

⬅️ [El esquema (SDL)](02-esquema-sdl.md) · ➡️ [N + 1 y @BatchMapping](04-n-mas-1-y-batchmapping.md)
