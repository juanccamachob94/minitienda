# TDD 5 · API GraphQL (pública)

- **Endpoint HTTP**: `POST http://localhost:8080/graphql` (queries y mutations)
- **Endpoint WebSocket**: `ws://localhost:8080/graphql`, protocolo `graphql-transport-ws` (subscriptions)
- **IDE**: http://localhost:8080/graphiql
- **Esquema en texto**: `GET http://localhost:8080/graphql/schema`
- **Fuente**: [`graphql-gateway/src/main/resources/graphql/schema.graphqls`](../../graphql-gateway/src/main/resources/graphql/schema.graphqls)

## 5.1 Mapa de resolución

Qué método Java resuelve cada campo y a qué servicio llama:

| Campo | Resolver | Llama a |
|---|---|---|
| `Query.products` | `ProductGraphQlController.products` | `GET inventory /api/products` |
| `Query.product(sku)` | `ProductGraphQlController.product` | `GET inventory /api/products/{sku}` (404 → `null`) |
| `Query.orders(customerEmail)` | `OrderGraphQlController.orders` | `GET order /api/orders` |
| `Query.order(id)` | `OrderGraphQlController.order` | `GET order /api/orders/{id}` (404 → `null`) |
| `Query.notifications` | `MiscGraphQlController.notifications` | `GET notification /api/notifications` |
| `Query.dailySales(days)` | `MiscGraphQlController.dailySales` | `GET order /api/reports/daily-sales` |
| `Mutation.placeOrder` | `OrderGraphQlController.placeOrder` | `POST order /api/orders` |
| `Mutation.restock` | `ProductGraphQlController.restock` | `POST inventory /api/products/{sku}/restock` |
| `Subscription.orderStatusChanged` | `OrderStatusSubscriptionController` | Kafka `shop.orders.status-changed` |
| `Product.stockStatus` | `@SchemaMapping` (calculado en el gateway) | — |
| `OrderItem.product` | `@BatchMapping` (una llamada por respuesta) | `GET inventory /api/products?sku=…` |
| Resto de campos | Resolución por propiedad (mismo nombre en el record) | — |

## 5.2 Operaciones de ejemplo

### Catálogo

```graphql
query {
  products { sku name price available stockStatus }
}
```

### Crear un pedido (con variables)

```graphql
mutation PlaceOrder($input: PlaceOrderInput!) {
  placeOrder(input: $input) {
    id status total
    items { sku quantity unitPrice product { name } }
  }
}
```

```json
{ "input": { "customerEmail": "ana@test.com", "items": [ { "sku": "KB-001", "quantity": 1 } ] } }
```

### Varias cosas en una sola petición

```graphql
query Panel($email: String!) {
  orders(customerEmail: $email) { id status total }
  notifications(customerEmail: $email) { subject sentAt }
  dailySales { day orders revenue }
}
```

Una petición, tres servicios. Esto es lo que justifica el BFF.

### Suscripción

```graphql
subscription { orderStatusChanged(orderId: 7) { orderId previousStatus status reason occurredAt } }
```

Sin `orderId` recibe los cambios de todos los pedidos (panel de administración).

## 5.3 Formato de errores

GraphQL responde **HTTP 200** aunque haya errores: van en el arreglo `errors`, y `data` contiene lo
que sí se pudo resolver.

```json
{
  "errors": [{
    "message": "Productos inexistentes: NOPE",
    "locations": [{ "line": 1, "column": 12 }],
    "path": ["placeOrder"],
    "extensions": { "classification": "BAD_REQUEST", "service": "order-service", "httpStatus": 400 }
  }],
  "data": null
}
```

| `classification` | Cuándo |
|---|---|
| `BAD_REQUEST` | El servicio respondió 400, 409 o 422 |
| `NOT_FOUND` | El servicio respondió 404 (en campos que no admiten `null`) |
| `INTERNAL_ERROR` | 5xx, servicio caído, o un error no previsto (sin detalles internos) |
| `ValidationError` | La consulta no respeta el esquema (campo inexistente, tipo incorrecto). Lo genera GraphQL antes de ejecutar nada |

Los campos que admiten `null` (`product`, `order`) devuelven `null` cuando el recurso no existe, en
vez de un error: "no existe" es una respuesta válida, no una falla.

## 5.4 Seguridad y límites

- **CORS / Origin**: `spring.graphql.cors.allowed-origins` (por defecto `http://localhost:5173`).
  Se aplica también al *handshake* del WebSocket.
- **Sin autenticación** en esta versión (fuera de alcance).
- En producción se agregaría: límite de profundidad y complejidad de consultas, *persisted queries*,
  y deshabilitar GraphiQL.

---

⬅️ [4 · API REST](04-api-rest.md) · ➡️ [6 · Flujos](06-flujos.md)
