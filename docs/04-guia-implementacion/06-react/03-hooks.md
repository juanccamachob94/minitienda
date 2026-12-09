# React 3 · Hooks: estado, efectos, memoria y hooks propios

Un **hook** es una función que empieza con `use` y le da a un componente capacidades de React
(estado, efectos, contexto…).

## Las dos reglas de los hooks

1. Llámalos **solo en el nivel superior** del componente: nunca dentro de `if`, bucles o funciones
   internas. React los identifica **por el orden** de llamada.
2. Llámalos **solo** desde componentes o desde otros hooks.

```tsx
// ❌
if (logged) { const [x, setX] = useState(0) }
// ✅
const [x, setX] = useState(0)
if (logged) { ... }
```

## `useState`: memoria del componente

```tsx
const [draft, setDraft] = useState(email)       // valor inicial (solo en el primer render)
```

- `setDraft(nuevo)` **programa** un nuevo render; `draft` no cambia en la ejecución actual.
- El estado es **inmutable**: no hagas `lista.push(x)`; crea una lista nueva.

### La forma funcional

```tsx
setEvents((previous) => [...previous, event])   // OrderDetailPage
```

Cuando el nuevo valor depende del anterior, usa una función: React te da el **último** valor
garantizado. Con `setEvents([...events, event])` dentro de un callback (como `onData` de una
suscripción) podrías usar un `events` **viejo** capturado por el cierre (*stale closure*) y perder
eventos.

### Inicialización perezosa

```tsx
const [value, setValue] = useState<T>(() => {        // función: se ejecuta UNA vez
  const stored = localStorage.getItem(key)
  return stored !== null ? (JSON.parse(stored) as T) : initialValue
})
```

Sin la función, `localStorage.getItem` y `JSON.parse` se ejecutarían en **cada** render (aunque el
resultado se ignore).

### Inputs controlados

```tsx
<input value={draft} onChange={(e) => setDraft(e.target.value)} />
```

React es la **fuente de verdad** del valor. En `Layout`, el input del email tiene su propio estado
local (`draft`) y solo se aplica al contexto al enviar el formulario.

## `useEffect`: sincronizar con algo externo

```tsx
useEffect(() => {
  localStorage.setItem(key, JSON.stringify(value))    // efecto: fuera del mundo de React
}, [key, value])                                       // dependencias: cuándo re-ejecutarlo
```

| Dependencias | Se ejecuta |
|---|---|
| `[a, b]` | Tras el primer render y cada vez que cambie `a` o `b` |
| `[]` | Solo tras el primer render (montaje) |
| (sin arreglo) | Tras **cada** render (casi nunca es lo que quieres) |

### Limpieza

```tsx
useEffect(() => {
  if (status === 'PENDING') startPolling(3000)
  else stopPolling()
  return () => stopPolling()               // limpieza: antes del siguiente efecto y al desmontar
}, [status, startPolling, stopPolling])
```

Si un efecto abre algo (intervalo, suscripción, conexión), **devuelve una función que lo cierre**.
StrictMode monta-desmonta-monta en desarrollo precisamente para delatar efectos sin limpieza.

### Cuándo NO usar `useEffect`

| Situación | En vez de un efecto |
|---|---|
| Calcular un valor a partir de props/estado | Calcúlalo directamente al renderizar (o `useMemo`) |
| Responder a un clic | Hazlo en el manejador del evento |
| Pedir datos al servidor | Una librería de datos (Apollo `useQuery`) |

Los efectos son para **sincronizar con sistemas externos** (localStorage, temporizadores, APIs del
navegador), no para "hacer cosas cuando cambia algo".

## `useMemo`: no recalcular sin necesidad

```tsx
const byCategory = useMemo(() => {
  const groups = new Map<string, Product[]>()
  for (const product of data?.products ?? []) {
    groups.set(product.category, [...(groups.get(product.category) ?? []), product])
  }
  return [...groups.entries()]
}, [data])
```

Recalcula la agrupación solo cuando cambian los productos, no cada vez que el catálogo se
re-renderiza (al agregar algo al carrito, por ejemplo). Úsalo para cálculos costosos o para
mantener la **misma referencia** de un objeto entre renders. No lo pongas en todo: también tiene costo.

(`useCallback(fn, deps)` es lo mismo para funciones. El React Compiler, opcional en React 19,
puede aplicar estas memorizaciones automáticamente.)

## `useContext`, `useReducer`

Se explican en el [capítulo 4](04-estado-global-context-reducer.md).

## Hooks personalizados

Una función `useAlgo` que usa otros hooks. Encapsula lógica reutilizable:

```tsx
export function useLocalStorage<T>(key: string, initialValue: T) {
  const [value, setValue] = useState<T>(() => { ... })
  useEffect(() => { localStorage.setItem(key, JSON.stringify(value)) }, [key, value])
  return [value, setValue] as const          // "as const": tupla [T, setter], no un arreglo genérico
}

// Uso: igual que useState, pero persiste
const [email, setEmail] = useLocalStorage('minitienda.email', 'ana@test.com')
```

Otros del proyecto: `useCart()`, `useCustomer()`, y los de Apollo (`useQuery`, `useMutation`,
`useSubscription`) y React Router (`useParams`, `useNavigate`).

## 🧪 Compruébalo

1. En `OrderDetailPage`, cambia `setEvents((previous) => [...previous, event])` por
   `setEvents([...events, event])`. Funciona en casos simples, pero el callback `onData` puede
   haber capturado un `events` viejo: con varios eventos seguidos (el LiveFeed del panel de
   admin con varios pedidos a la vez) puedes perder algunos. La forma funcional nunca falla.
2. Quita el `return () => stopPolling()` y navega entre pedidos: el polling de un pedido anterior
   seguirá activo (mira la pestaña *Network*).

## Para recordar

- 💡 Hooks en el nivel superior, siempre en el mismo orden.
- 💡 `setX(prev => ...)` cuando dependes del valor anterior.
- 💡 `useEffect` solo para sincronizar con el exterior, con limpieza.
- 💡 Hooks propios para reutilizar lógica.

---

⬅️ [Proyecto con Vite](02-proyecto-vite.md) · ➡️ [Estado global: Context + useReducer](04-estado-global-context-reducer.md)
