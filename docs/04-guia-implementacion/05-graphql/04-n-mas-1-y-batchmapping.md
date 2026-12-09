# GraphQL 4 · El problema N + 1 y `@BatchMapping`

## El problema

```graphql
query {
  orders(customerEmail: "ana@test.com") {     # 10 pedidos
    items {                                    # 3 líneas cada uno
      product { name }                         # ← ¿cuántas llamadas a inventory?
    }
  }
}
```

Con un resolver "normal" (`@SchemaMapping`) para `OrderItem.product`, GraphQL lo ejecuta **una vez
por línea**:

```text
GET /api/orders?customerEmail=ana@test.com      1
GET /api/products/KB-001                         + 30 (una por línea)
GET /api/products/MS-001
...
```

**1 + N** llamadas. Con 50 pedidos, 151 llamadas HTTP para una pantalla.

## La solución: agrupar (DataLoader)

La idea, de Facebook, se llama **DataLoader**:

1. Mientras se resuelve un nivel del árbol, en vez de llamar en el acto, cada resolver **anota**
   la clave que necesita (`"KB-001"`).
2. Cuando el nivel termina, el DataLoader hace **una** llamada con todas las claves
   (`?sku=KB-001&sku=MS-001…`).
3. Reparte los resultados a cada resolver.

```mermaid
sequenceDiagram
    participant E as Motor GraphQL
    participant B as @BatchMapping product()
    participant I as inventory-service
    E->>E: resuelve orders → 10 pedidos, 30 líneas
    E->>B: product([30 líneas])
    B->>I: GET /api/products?sku=KB-001&sku=MS-001&sku=PAD-001
    I-->>B: 3 productos
    B-->>E: Map<línea, producto> (30 entradas)
```

## En Spring for GraphQL: `@BatchMapping`

```java
@BatchMapping(typeName = "OrderItem", field = "product")
public Map<OrderItem, Product> product(List<OrderItem> items) {
    List<String> skus = items.stream().map(OrderItem::sku).distinct().toList();
    log.debug("BatchMapping: {} líneas -> 1 llamada a inventory con {} SKU", items.size(), skus.size());

    Map<String, Product> bySku = inventory.findBySkus(skus).stream()
            .collect(Collectors.toMap(Product::sku, Function.identity()));

    Map<OrderItem, Product> result = new LinkedHashMap<>();
    for (OrderItem item : items) {
        result.put(item, bySku.get(item.sku()));      // null si el producto ya no existe
    }
    return result;
}
```

| Detalle | Por qué |
|---|---|
| Recibe `List<OrderItem>` | **Todas** las líneas de la respuesta, de todos los pedidos |
| Devuelve `Map<OrderItem, Product>` | Spring necesita saber qué producto va con cada línea. También puede devolver `List<Product>` en el **mismo orden** |
| `OrderItem` es un record | Los records tienen `equals`/`hashCode` por valor: sirven de clave del mapa |
| `LinkedHashMap` y no `Collectors.toMap` | `toMap` lanza `NullPointerException` con valores `null` (producto borrado) |
| `.distinct()` | 30 líneas pueden ser solo 3 SKU distintos |

Por debajo, Spring registra un `DataLoader` y lo conecta. También puedes registrarlos a mano con
`BatchLoaderRegistry` si necesitas más control.

## Por qué el endpoint `?sku=A&sku=B` existe en inventory-service

El lote solo funciona si el servicio de abajo **acepta varias claves en una llamada**. Por eso
`GET /api/products` acepta `sku` repetido, y el repositorio usa `WHERE sku IN (:skus)`. Diseñar
APIs internas "aptas para lotes" es parte de pensar en GraphQL.

## La prueba que lo protege

```java
@GraphQlTest(OrderGraphQlController.class)
class OrderGraphQlControllerTest {
    @Test
    void resuelveLosProductosDeTodasLasLineasConUnaSolaLlamada() {
        // 2 pedidos, 3 líneas
        ...
        verify(inventory, times(1)).findBySkus(anyCollection());
    }
}
```

## 🧪 Compruébalo

```bash
cd docker-dev && make logs graphql-gateway
```

En GraphiQL:

```graphql
query { orders { id items { sku product { name } } } }
```

En el log:

```text
BatchMapping: 14 líneas -> 1 llamada a inventory con 6 SKU
```

Ahora cámbialo a `@SchemaMapping(typeName = "OrderItem", field = "product")` con un método
`Product product(OrderItem item)` que llame a `inventory.findBySku(item.sku())`, reinicia y repite.
Cuenta las llamadas en `make logs inventory-service` (activa
`logging.level.org.springframework.web: DEBUG`). Luego deshaz el cambio.

## Relación con el N + 1 de JPA

Es el **mismo problema** en otra capa:

| Capa | Síntoma | Solución |
|---|---|---|
| JPA (order-service) | Una consulta SQL por pedido para sus líneas | `@EntityGraph` / `JOIN FETCH` ([Spring Boot 5](../02-spring-boot/05-jpa.md)) |
| GraphQL (gateway) | Una llamada HTTP por línea para su producto | `@BatchMapping` / DataLoader |

## Para recordar

- 💡 Un resolver por elemento de una lista = N + 1.
- 💡 `@BatchMapping` recibe todos los padres y devuelve un mapa padre → valor.
- 💡 El servicio de abajo debe aceptar consultas por lote.

---

⬅️ [Spring for GraphQL](03-spring-for-graphql.md) · ➡️ [Errores](05-errores.md)
