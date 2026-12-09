# React 7 · Tiempo real: suscripciones y polling

## Tres técnicas, tres usos en la app

| Técnica | Cómo | Dónde | Por qué ahí |
|---|---|---|---|
| **Suscripción** (push) | `useSubscription` por WebSocket | Detalle del pedido, feed del admin | El servidor sabe cuándo cambia: latencia mínima |
| **Polling** (pull) | `pollInterval` / `startPolling` | Bandeja de correos, ventas, pedido PENDING | Simple; no hay evento específico o sirve de red de seguridad |
| **Refetch tras evento** | `refetch()` en `onData` | Detalle del pedido | El evento trae poco; se recarga el objeto completo |

## 1. `useSubscription`

```tsx
useSubscription<{ orderStatusChanged: OrderStatusEvent }>(ORDER_STATUS_CHANGED, {
  variables: { orderId: id },
  onData: ({ data: result }) => {
    const event = result.data?.orderStatusChanged
    if (event) {
      setEvents((previous) => [...previous, event])     // historial en pantalla
      void refetch()                                     // recargar el pedido completo
    }
  },
})
```

```ts
export const ORDER_STATUS_CHANGED = gql`
  subscription OrderStatusChanged($orderId: ID) {
    orderStatusChanged(orderId: $orderId) { orderId status previousStatus reason occurredAt }
  }
`
```

- Al montar el componente, Apollo envía `subscribe` por el WebSocket (el `split` lo enruta).
- `onData` se llama por **cada** evento. También existe `data` (el último evento) como valor de
  retorno.
- Al desmontar (cambiar de página), Apollo envía `complete` y el servidor cancela el `Flux`.
- Con `retryAttempts: Infinity`, si el gateway se reinicia, `graphql-ws` reconecta y Apollo
  **re-suscribe** solo.

### Feed del admin: sin filtro

```tsx
function LiveFeed() {
  const [events, setEvents] = useState<OrderStatusEvent[]>([])
  useSubscription<{ orderStatusChanged: OrderStatusEvent }>(ORDER_STATUS_CHANGED, {
    onData: ({ data }) => {
      const event = data.data?.orderStatusChanged
      if (event) setEvents((previous) => [event, ...previous].slice(0, 15))   // últimos 15
    },
  })
  ...
}
```

Sin `orderId` → el servidor no filtra → todos los cambios.

## 2. La carrera: cuando el evento llega antes que la suscripción

```mermaid
sequenceDiagram
    participant U as CartPage
    participant D as OrderDetailPage
    participant S as Servidor
    U->>S: placeOrder → PENDING
    U->>D: navigate(/orders/7)
    Note over S: ~0.5–1 s: inventario confirma<br/>evento emitido a 0 suscriptores
    D->>S: subscribe(orderId: 7)
    Note over D: 😱 nunca llegará CONFIRMED
```

Una suscripción **solo ve el futuro**. Además, la caché ya tiene el pedido (lo devolvió la
mutación) con `PENDING`, así que con `cache-first` ni siquiera se consultaría al servidor.

### La solución en tres capas

```tsx
const { data, loading, error, refetch, startPolling, stopPolling } = useQuery<{ order: Order | null }>(ORDER, {
  variables: { id },
  fetchPolicy: 'cache-and-network',              // 1) siempre pregunta al servidor al montar
})

const status = data?.order?.status
useEffect(() => {
  if (status === 'PENDING') startPolling(3000)  // 2) red de seguridad mientras no haya estado final
  else stopPolling()
  return () => stopPolling()
}, [status, startPolling, stopPolling])

useSubscription(ORDER_STATUS_CHANGED, { ... })  // 3) el camino rápido cuando sí llega a tiempo
```

| Capa | Cubre |
|---|---|
| `cache-and-network` | El pedido ya se resolvió antes de montar la página |
| Polling mientras PENDING | El evento se perdió en la ventana entre la consulta y la suscripción, o el WebSocket está caído |
| Suscripción | El caso normal: actualización inmediata |

Patrón general: **estado actual (query) + cambios (subscription) + reconciliación (polling o
refetch)**. Se usa igual en chats, tableros y notificaciones.

## 3. Polling simple

```tsx
// InboxPage: los correos llegan por Kafka a notification-service, que no emite eventos al navegador
const { data } = useQuery(NOTIFICATIONS, { variables: { customerEmail: email }, pollInterval: 2000 })
```

Polling es perfectamente válido cuando la latencia de unos segundos es aceptable y crear un canal
de eventos no compensa. Apollo deja de hacer polling cuando el componente se desmonta.

## 4. Push vs pull: cuándo usar cada uno

| | Push (WebSocket) | Pull (polling) |
|---|---|---|
| Latencia | Inmediata | Hasta el intervalo |
| Carga en el servidor | Conexión abierta por cliente | Una petición por intervalo por cliente |
| Complejidad | Conexiones, reconexión, escalado, la carrera | Mínima |
| Si se pierde un mensaje | Hay que reconciliar | Se corrige solo en la siguiente vuelta |

## 🧪 Compruébalo

1. Abre la tienda en dos ventanas: en una el **Admin** (LiveFeed), en la otra crea pedidos.
   Los cambios aparecen en el admin en tiempo real.
2. DevTools → *Network* → filtro **WS** → la conexión `graphql` → *Messages*: verás
   `connection_init`, `subscribe`, `next` y `complete`.
3. `make restart graphql-gateway` con la tienda abierta: el WebSocket se cae y se reconecta solo
   (mira los mensajes nuevos de `connection_init`).
4. Crea un pedido y observa el detalle: normalmente verás **"Ninguno todavía"** en "Eventos recibidos
   por WebSocket" aunque el estado diga Confirmado. Es la carrera, resuelta por `cache-and-network`.
   Con un pedido grande o con inventario detenido unos segundos, sí verás llegar el evento.

---

⬅️ [Apollo Client](06-apollo-client.md) · ➡️ [Pruebas y build](08-pruebas-y-build.md)
