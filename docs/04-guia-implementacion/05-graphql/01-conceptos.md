# GraphQL 1 · Conceptos

## El problema que resuelve

La pantalla "Detalle del pedido" necesita: el pedido, sus líneas y, por cada línea, el **nombre
actual** del producto. Con REST:

```text
GET /api/orders/7                         → pedido + líneas (solo SKU)
GET /api/products/KB-001                  → nombre
GET /api/products/MS-001                  → nombre
```

Tres viajes (o un endpoint a medida para esa pantalla), y cada respuesta trae campos que la
pantalla no usa. Con GraphQL:

```graphql
query {
  order(id: 7) {
    status
    total
    items { quantity product { name } }
  }
}
```

**Una** petición, y la respuesta tiene **exactamente** esa forma:

```json
{ "data": { "order": { "status": "CONFIRMED", "total": 3247,
    "items": [ { "quantity": 2, "product": { "name": "Teclado mecánico" } },
               { "quantity": 1, "product": { "name": "Mouse inalámbrico" } } ] } } }
```

## Ideas clave

| Idea | Significado |
|---|---|
| **Un endpoint** | Todo entra por `POST /graphql` (y `ws://.../graphql` para tiempo real) |
| **El cliente elige los campos** | Sin *over-fetching* (traer de más) ni *under-fetching* (tener que pedir más) |
| **Esquema tipado** | Un contrato que el servidor **valida** antes de ejecutar: un campo inexistente es un error inmediato |
| **Grafo** | Los tipos se relacionan (`Order → OrderItem → Product`) y se navegan en una sola consulta |
| **Introspección** | El esquema se puede consultar: herramientas como GraphiQL autocompletan |

## Las tres operaciones

| Operación | Para | Transporte en MiniTienda |
|---|---|---|
| `query` | Leer | HTTP POST |
| `mutation` | Escribir | HTTP POST |
| `subscription` | Recibir eventos en tiempo real | WebSocket (`graphql-transport-ws`) |

## Anatomía de una petición

```graphql
query MisPedidos($email: String!) {          # tipo + nombre (opcional) + variables
  orders(customerEmail: $email) {             # campo raíz con argumento
    id
    status
    total
    ...                                       # (fragmentos: ver capítulo 2)
  }
}
```

```json
{ "email": "ana@test.com" }                   // variables, aparte
```

Por HTTP viaja así:

```bash
curl -s localhost:8080/graphql -H 'content-type: application/json' -d '{
  "query": "query MisPedidos($email: String!) { orders(customerEmail: $email) { id status total } }",
  "variables": { "email": "ana@test.com" }
}'
```

💡 Usa **siempre variables** en vez de concatenar valores en la consulta: evitas problemas de
escape, el servidor puede cachear el documento y es más seguro.

## Anatomía de una respuesta

```json
{
  "data": { ... },          // lo que se pudo resolver
  "errors": [ ... ]         // opcional: lo que falló, con "path" y "extensions"
}
```

- El código HTTP suele ser **200** aunque haya errores.
- Puede haber **datos parciales**: si `notifications` falla pero `orders` no, recibes los pedidos y
  un error en `notifications`.

## Cómo se ejecuta: resolvers

Cada campo tiene una función que lo resuelve (*resolver* o *data fetcher*). La ejecución recorre
el árbol de la consulta:

```mermaid
flowchart TB
    Q["Query.order(id: 7)<br/>→ OrderGraphQlController.order()<br/>→ GET order-service"] --> S["Order.status<br/>(propiedad del record)"]
    Q --> I["Order.items<br/>(propiedad del record)"]
    I --> P["OrderItem.product<br/>→ @BatchMapping<br/>→ GET inventory ?sku=..."]
```

Si el cliente no pide `product`, **ese resolver no se ejecuta** y no hay llamada a inventario.
Pagas solo por lo que pides.

## GraphQL vs REST: cuándo cada uno

| GraphQL brilla | REST brilla |
|---|---|
| Frontends con pantallas que combinan datos de varias fuentes | APIs públicas simples, recursos claros |
| Varios clientes (web, móvil) con necesidades distintas | Caché HTTP (GET cacheable por URL, CDN) |
| Evolución sin versiones (agregar campos no rompe) | Subida/descarga de archivos |
| Tiempo real integrado (suscripciones) | Comunicación entre microservicios |

MiniTienda usa **ambos**: REST entre servicios, GraphQL hacia el navegador ([ADR-006](../../02-adr/ADR-006-graphql-como-bff.md)).

## 🧪 Compruébalo en GraphiQL

Abre http://localhost:8080/graphiql:

1. Escribe `query { pro` y usa Ctrl+Espacio: autocompletado gracias a la introspección.
2. Pide un campo que no existe (`products { color }`): error de validación **sin ejecutar nada**.
3. Abre el panel de documentación (📖): el esquema completo, con las descripciones `"""…"""`.
4. Ejecuta la consulta de "varias cosas en una sola petición" del [TDD 5](../../03-tdd/05-api-graphql.md).

## Para recordar

- 💡 Un endpoint, el cliente elige los campos, el esquema es el contrato.
- 💡 query / mutation / subscription.
- 💡 Respuesta = `data` + `errors`, normalmente con HTTP 200.
- 💡 Cada campo tiene un resolver; solo se ejecuta si se pide.

---

⬅️ [Kafka: garantías](../04-kafka/06-garantias-idempotencia-outbox.md) · ➡️ [El esquema (SDL)](02-esquema-sdl.md)
