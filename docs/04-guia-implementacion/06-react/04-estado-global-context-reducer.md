# React 4 · Estado global: Context + useReducer (el carrito)

## ¿Qué estado es "global"?

| Estado | Dónde vive | Por qué |
|---|---|---|
| Datos del servidor (productos, pedidos) | **Caché de Apollo** | No es "tu" estado: es una copia del servidor. Apollo lo cachea, lo refresca y lo comparte |
| Carrito | **Context + useReducer** | Estado del cliente que necesitan varias pantallas (catálogo, carrito, cabecera) |
| Email del cliente | **Context + useLocalStorage** | Igual: lo usan varias pantallas |
| Texto de un input | **useState local** | Solo le importa a ese componente |

Regla: el estado vive **lo más abajo posible**, y solo sube cuando varios componentes lo necesitan.

## El problema: *prop drilling*

Sin contexto, el carrito tendría que bajar por props `App → Layout → (nav)` y `App → CatalogPage
→ ProductCard`, atravesando componentes que no lo usan. **Context** permite que cualquier
componente del árbol lo lea directamente.

## Paso 1 · El reducer: toda la lógica, pura

```ts
export type CartState = CartLine[]

export type CartAction =                       // unión discriminada
  | { type: 'add'; product: { sku: string; name: string; price: number } }
  | { type: 'setQuantity'; sku: string; quantity: number }
  | { type: 'remove'; sku: string }
  | { type: 'clear' }

export function cartReducer(state: CartState, action: CartAction): CartState {
  switch (action.type) {
    case 'add': {
      const existing = state.find((line) => line.sku === action.product.sku)
      if (existing) {
        return state.map((line) =>
          line.sku === action.product.sku ? { ...line, quantity: line.quantity + 1 } : line,
        )
      }
      return [...state, { ...action.product, quantity: 1 }]
    }
    case 'setQuantity':
      if (action.quantity <= 0) {
        return state.filter((line) => line.sku !== action.sku)
      }
      return state.map((line) => (line.sku === action.sku ? { ...line, quantity: action.quantity } : line))
    case 'remove':
      return state.filter((line) => line.sku !== action.sku)
    case 'clear':
      return []
  }
}
```

| Principio | Por qué |
|---|---|
| **Función pura** `(estado, acción) → estadoNuevo` | Sin efectos: se prueba sin navegador ni React |
| **Inmutabilidad** (`map`, `filter`, `...spread`) | React decide si re-renderizar comparando **referencias**. Si mutas el arreglo, la referencia es la misma y la UI no se actualiza |
| **Unión discriminada** | Dentro de `case 'add'`, TypeScript sabe que existe `action.product`. Y si agregas un tipo de acción sin manejarlo, el `switch` deja de ser exhaustivo y TS lo detecta |
| **Acciones con intención** (`add`, `clear`) | Describen *qué pasó*, no *cómo cambiar el estado*. Igual que los eventos de Kafka |

## Paso 2 · El contexto

```ts
export interface CartContextValue {
  lines: CartState
  dispatch: Dispatch<CartAction>
}

export const CartContext = createContext<CartContextValue | null>(null)
```

`null` por defecto: significa "no hay *Provider*" (y el hook lo detectará).

## Paso 3 · El Provider

```tsx
const STORAGE_KEY = 'minitienda.cart'

function loadCart(): CartState {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]') as CartState
  } catch {
    return []                                   // localStorage corrupto: empezar vacío
  }
}

export function CartProvider({ children }: { children: ReactNode }) {
  const [lines, dispatch] = useReducer(cartReducer, undefined, loadCart)   // init perezoso

  useEffect(() => {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(lines))               // persistir
  }, [lines])

  return <CartContext.Provider value={{ lines, dispatch }}>{children}</CartContext.Provider>
}
```

- `useReducer(reducer, arg, init)`: el estado inicial es `init(arg)`, calculado **una vez**.
- El efecto persiste en cada cambio: recargar la página conserva el carrito.

## Paso 4 · El hook de acceso

```ts
export function useCart() {
  const context = useContext(CartContext)
  if (!context) {
    throw new Error('useCart debe usarse dentro de <CartProvider>')
  }
  return context                                 // tipo CartContextValue, sin null
}
```

Ventajas: un error claro si olvidas el Provider, y los componentes no importan el contexto
directamente.

## Paso 5 · Usarlo

```tsx
// CatalogPage: despachar acciones
const { lines, dispatch } = useCart()
<ProductCard onAdd={(p) => dispatch({ type: 'add', product: { sku: p.sku, name: p.name, price: p.price } })} />

// Layout: leer
<NavLink to="/cart">Carrito ({cartCount(lines)})</NavLink>

// CartPage: tras crear el pedido
dispatch({ type: 'clear' })
```

## Rendimiento: cuándo Context no basta

Cuando el valor del contexto cambia, **todos** los componentes que lo usan se re-renderizan. Para
un carrito es perfecto. Para estado que cambia muy seguido y que leen muchos componentes, hay
librerías con suscripciones selectivas (Zustand, Redux Toolkit, Jotai). El patrón reducer +
acciones es el mismo que usa Redux: lo que aprendiste aquí se transfiere.

## 🧪 Compruébalo

```bash
npm test
```

```text
✓ src/cart/cartReducer.test.ts (5 tests)
  ✓ agrega un producto nuevo con cantidad 1
  ✓ suma 1 si el producto ya estaba
  ✓ no modifica el estado original (inmutabilidad)
  ✓ elimina la línea si la cantidad llega a 0
  ✓ calcula el total
```

Experimento: cambia el caso `'add'` para que haga `existing.quantity++; return state`. La prueba
de inmutabilidad no lo cubre exactamente, pero en el navegador verás que el contador del carrito
**no se actualiza** al agregar otra unidad. Ese es el bug de mutar el estado.

## Para recordar

- 💡 Datos del servidor → Apollo; estado del cliente compartido → Context.
- 💡 Reducer puro e inmutable, con acciones tipadas como unión discriminada.
- 💡 Provider + hook `useX()` que valida que el Provider exista.

---

⬅️ [Hooks](03-hooks.md) · ➡️ [React Router](05-react-router.md)
