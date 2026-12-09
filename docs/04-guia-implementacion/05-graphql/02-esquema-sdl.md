# GraphQL 2 · El esquema (SDL)

Archivo: `graphql-gateway/src/main/resources/graphql/schema.graphqls`. Spring for GraphQL carga
automáticamente todos los `*.graphqls` de `classpath:graphql/`.

Enfoque **schema-first**: primero el contrato, luego el código que lo implementa. Frontend y
backend pueden trabajar en paralelo desde el día uno.

## 1. Tipos raíz

```graphql
type Query {
  products: [Product!]!
  product(sku: ID!): Product
  orders(customerEmail: String): [Order!]!
  order(id: ID!): Order
  notifications(customerEmail: String!): [Notification!]!
  dailySales(days: Int = 7): [DailySales!]!
}

type Mutation {
  placeOrder(input: PlaceOrderInput!): Order!
  restock(sku: ID!, quantity: Int!): Product!
}

type Subscription {
  orderStatusChanged(orderId: ID): OrderStatusEvent!
}
```

`Query`, `Mutation` y `Subscription` son los **puntos de entrada**. Sus campos son las
"operaciones" disponibles. Los argumentos pueden tener **valores por defecto** (`days: Int = 7`).

## 2. Tipos escalares

| Escalar | Java | Nota |
|---|---|---|
| `String` | `String` | |
| `Int` | `int` / `Integer` | 32 bits con signo |
| `Float` | `double` / `BigDecimal` | Doble precisión. Para dinero en producción se suele definir un escalar `Decimal` propio |
| `Boolean` | `boolean` | |
| `ID` | `String` / `Long` | Se serializa como texto. Indica "identificador", útil para cachés como Apollo |

Fechas: se exponen como `String` ISO-8601. (Se pueden definir escalares propios como `DateTime`
con `graphql-java-extended-scalars`.)

## 3. Nulabilidad: el `!`

| Declaración | Puede ser… |
|---|---|
| `String` | un texto o `null` |
| `String!` | siempre un texto |
| `[Product]` | `null`, o lista que puede contener `null` |
| `[Product!]!` | siempre una lista (quizá vacía), sin elementos `null` ✅ lo más habitual |

Decisiones del esquema:

- `product(sku): Product` **sin `!`**: "no existe" se responde con `null`, no con un error.
- `OrderItem.product: Product` **sin `!`**: si un producto se borró del catálogo, el pedido
  histórico sigue mostrándose.
- `description: String`: opcional en la base.

⚠️ **Propagación de nulos**: si un campo `!` resuelve `null` (o falla), GraphQL pone en `null` a su
**padre**, y si el padre también es `!`, sube más. Por eso no conviene marcar como `!` campos que
dependen de otros servicios.

## 4. Tipos objeto, enums e inputs

```graphql
type Product {
  sku: ID!
  name: String!
  price: Float!
  available: Int!
  "Campo CALCULADO en el gateway: no existe en inventory-service."
  stockStatus: StockStatus!
}

enum StockStatus { IN_STOCK  LOW_STOCK  OUT_OF_STOCK }

input PlaceOrderInput {
  customerEmail: String!
  items: [OrderItemInput!]!
}

input OrderItemInput {
  sku: ID!
  quantity: Int!
}
```

| Concepto | Para qué |
|---|---|
| `type` | Datos que **salen** |
| `input` | Datos que **entran** (argumentos). Un `type` no se puede usar como argumento |
| `enum` | Valores cerrados. Se valida: `status: "ENVIADO"` sería rechazado |
| `"texto"` / `"""texto"""` | Documentación que aparece en GraphiQL |

El esquema **no** tiene por qué copiar la API REST: `stockStatus` no existe en inventory-service y
`reserved` no se expone. El BFF da forma a los datos **para la pantalla**.

## 5. Del lado del cliente: alias, fragmentos y variables

### Alias: el mismo campo dos veces

```graphql
query {
  teclado: product(sku: "KB-001") { name available }
  monitor: product(sku: "MON-32") { name available }
}
```

### Fragmentos: reutilizar selecciones

```graphql
fragment ProductFields on Product {
  sku name price available stockStatus
}

query {
  products { ...ProductFields category }
}
```

store-web define `ProductFields` y `OrderFields` en `src/graphql/operations.ts` y los usa en varias
consultas.

### Directivas `@include` / `@skip`

```graphql
query Pedido($id: ID!, $conProductos: Boolean!) {
  order(id: $id) {
    status
    items { sku product @include(if: $conProductos) { name } }
  }
}
```

## 6. Evolución del esquema sin versiones

| Cambio | ¿Rompe a los clientes? |
|---|---|
| Agregar un campo o un tipo | No (nadie lo está pidiendo) |
| Agregar un argumento opcional | No |
| Quitar o renombrar un campo | **Sí** |
| Cambiar `String` → `String!` en un **resultado** | No |
| Cambiar `String` → `String!` en un **argumento** | **Sí** (los que enviaban null fallan) |

Para retirar un campo: `oldField: String @deprecated(reason: "Usa newField")`, esperar a que los
clientes migren y luego quitarlo.

## 🧪 Compruébalo

```bash
curl -s localhost:8080/graphql/schema | head -30          # el esquema impreso
```

Agrega un campo `reserved: Int!` a `Product` en el esquema, reinicia el gateway
(`make restart graphql-gateway`) y pídelo en GraphiQL. Funciona sin escribir Java: el record
`Product` del gateway… ¿tiene ese campo? Si no, verás un error. Ese es el siguiente capítulo.

---

⬅️ [Conceptos](01-conceptos.md) · ➡️ [Spring for GraphQL](03-spring-for-graphql.md)
