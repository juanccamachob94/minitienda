# React 6 · Apollo Client 4: queries, mutations y caché normalizada

## Paso 1 · El cliente

```ts
import { ApolloClient, ApolloLink, HttpLink, InMemoryCache } from '@apollo/client'
import { GraphQLWsLink } from '@apollo/client/link/subscriptions'
import { OperationTypeNode } from 'graphql'
import { createClient } from 'graphql-ws'

const httpLink = new HttpLink({ uri: '/graphql' })

const wsProtocol = window.location.protocol === 'https:' ? 'wss' : 'ws'
const wsLink = new GraphQLWsLink(
  createClient({
    url: `${wsProtocol}://${window.location.host}/graphql`,
    retryAttempts: Infinity,          // si se reinicia el gateway, reconecta sola
    shouldRetry: () => true,
  }),
)

const link = ApolloLink.split(
  ({ operationType }) => operationType === OperationTypeNode.SUBSCRIPTION,
  wsLink,                              // suscripciones → WebSocket
  httpLink,                            // queries y mutations → HTTP
)

export const apolloClient = new ApolloClient({
  link,
  cache: new InMemoryCache({
    typePolicies: {
      Product: { keyFields: ['sku'] },
    },
  }),
})
```

| Pieza | Qué es |
|---|---|
| **Link** | Cadena de "middleware" por la que pasa cada operación (como filtros de servlet). El último envía la petición |
| `ApolloLink.split` | Bifurcación según una condición |
| `InMemoryCache` | Caché **normalizada** (paso 4) |
| `ApolloProvider` | Pone el cliente a disposición de los hooks |

**Novedades de Apollo 4** frente a la v3: los hooks se importan de `@apollo/client/react`;
`split` es `ApolloLink.split`; la condición recibe `operationType`; los errores se distinguen con
`CombinedGraphQLErrors.is(...)`; `rxjs` es dependencia.

```tsx
import { ApolloProvider } from '@apollo/client/react'
<ApolloProvider client={apolloClient}>...</ApolloProvider>
```

## Paso 2 · Operaciones con `gql`

```ts
export const PRODUCT_FIELDS = gql`
  fragment ProductFields on Product { sku name description category price available stockStatus }
`

export const PRODUCTS = gql`
  query Products {
    products { ...ProductFields }
  }
  ${PRODUCT_FIELDS}
`
```

`gql` convierte el texto en un AST. Los fragmentos se **interpolan** al final del documento que
los usa. Todas las operaciones viven en `src/graphql/operations.ts`.

## Paso 3 · `useQuery`: leer

```tsx
const { data, loading, error } = useQuery<{ products: Product[] }>(PRODUCTS)

if (loading) return <p>Cargando catálogo…</p>
if (error) return <ErrorMessage error={error} />
return <>{data?.products.map(...)}</>
```

- Se ejecuta al montar el componente; se re-ejecuta si cambian las `variables`.
- Devuelve también `refetch`, `startPolling`/`stopPolling`, `networkStatus`…

### Opciones que usa la app

```tsx
useQuery(ORDER, { variables: { id }, fetchPolicy: 'cache-and-network' })   // detalle de pedido
useQuery(NOTIFICATIONS, { variables: { customerEmail: email }, pollInterval: 2000 })   // bandeja
useQuery(DAILY_SALES, { variables: { days: 7 }, pollInterval: 5000 })      // ventas
```

### `fetchPolicy`: ¿caché o red?

| Política | Comportamiento | Cuándo |
|---|---|---|
| `cache-first` (por defecto) | Si está en caché, no va a la red | Datos que cambian poco (catálogo) |
| `cache-and-network` | Muestra la caché **y** consulta la red; actualiza al llegar | Datos que pueden haber cambiado (estado de un pedido) |
| `network-only` | Siempre red (y guarda en caché) | Siempre fresco |
| `no-cache` | Siempre red, sin guardar | Datos sensibles o de un solo uso |
| `cache-only` | Solo caché | Offline |

Con `cache-and-network`, `loading` puede ser `true` **teniendo ya datos** en caché. Por eso
`OrderDetailPage` usa `if (loading && !data)` para mostrar "Cargando…" solo la primera vez.

## Paso 4 · La caché normalizada

Apollo no guarda "la respuesta de la consulta X". **Descompone** cada respuesta en objetos y los
guarda **una vez** por identidad:

```text
ROOT_QUERY.products        → [ref Product:{"sku":"KB-001"}, ref Product:{"sku":"MS-001"}, ...]
Product:{"sku":"KB-001"}   → { sku, name, price, available: 50, stockStatus: "IN_STOCK" }
Order:7                    → { id, status, items: [...] }
```

- La identidad por defecto es `__typename` + `id`. `Product` no tiene `id`, por eso
  `keyFields: ['sku']`.
- Si dos consultas traen el mismo producto, hay **un solo** objeto en caché.

### La consecuencia mágica

```tsx
const [restock] = useMutation<{ restock: Product }>(RESTOCK)
restock({ variables: { sku: 'LTD-001', quantity: 5 } })
```

La mutación devuelve `{ sku: "LTD-001", available: 5, stockStatus: "IN_STOCK", ... }`. Apollo
reconoce `Product:{"sku":"LTD-001"}` y **actualiza ese objeto**: el catálogo, la tabla del admin y
cualquier otra pantalla que lo muestre se re-renderizan solas. Sin `refetch`, sin estado global
escrito a mano.

🧪 En una misma pestaña (la caché vive en memoria de esa pestaña): mira LTD-001 en el catálogo
("Agotado"), ve a Admin, reabastécelo y vuelve al catálogo **sin recargar**: el badge ya cambió,
y en *Network* verás que no hubo una nueva consulta `Products`.

## Paso 5 · `useMutation`: escribir

```tsx
const [placeOrder, { loading, error }] = useMutation<{ placeOrder: Order }>(PLACE_ORDER, {
  refetchQueries: [{ query: MY_ORDERS, variables: { customerEmail: email } }],
})

const submit = async () => {
  const result = await placeOrder({
    variables: { input: { customerEmail: email, items: lines.map((l) => ({ sku: l.sku, quantity: l.quantity })) } },
  })
  const order = result.data?.placeOrder
  if (order) {
    dispatch({ type: 'clear' })
    navigate(`/orders/${order.id}`)
  }
}
```

- `useMutation` **no** se ejecuta sola: devuelve la función y el estado de la última ejecución.
- `refetchQueries`: tras crear, vuelve a pedir "Mis pedidos". ¿Por qué no basta la caché? Porque
  un pedido **nuevo** no está en la lista cacheada: Apollo no sabe que debe agregarlo. (Alternativa:
  `update(cache, result)` para modificar la lista a mano, sin ir a la red.)
- Si la mutación falla con un error GraphQL, `placeOrder(...)` **lanza** y `error` se rellena: lo
  muestra `<ErrorMessage>`. (En producción conviene `try/catch` alrededor del `await`.)

## Paso 6 · Errores

```tsx
export function errorMessage(error: unknown): string {
  if (CombinedGraphQLErrors.is(error)) {              // el servidor respondió con "errors"
    return error.errors.map((e) => e.message).join(' · ')
  }
  if (error instanceof Error) {                       // red, servidor caído...
    return `Error de red: ${error.message}`
  }
  return 'Error desconocido'
}
```

## 🧪 Compruébalo con las DevTools

1. Pestaña *Network* → filtra por `graphql`: cada petición es un POST con `operationName`,
   `query` y `variables`.
2. Instala la extensión **Apollo Client DevTools**: explora la caché normalizada
   (`Product:{"sku":"KB-001"}`) y ejecuta consultas.
3. En el carrito, pon 50 unidades de `MON-32` (hay 2): el pedido se crea y luego pasa a REJECTED
   (stock insuficiente es un resultado de negocio, no un error). Pon 101 unidades: error de
   validación `items[0].quantity: debe ser menor que o igual a 100`, que viene de Bean Validation
   en order-service y atraviesa gateway y Apollo hasta la pantalla.

## Para recordar

- 💡 Links: HTTP para query/mutation, WebSocket para subscription.
- 💡 `useQuery` (automático) vs `useMutation` (bajo demanda).
- 💡 `fetchPolicy` decide entre caché y red.
- 💡 Caché normalizada por `__typename` + id (`keyFields`): las mutaciones que devuelven el objeto
  actualizan toda la app.

---

⬅️ [React Router](05-react-router.md) · ➡️ [Tiempo real](07-tiempo-real.md)
