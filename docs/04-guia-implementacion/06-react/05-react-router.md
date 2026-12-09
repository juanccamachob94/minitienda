# React 5 · Rutas con React Router 7

Una SPA (*Single Page Application*) tiene una sola página HTML; React Router cambia el componente
mostrado según la URL **sin recargar**, y mantiene el botón "atrás" funcionando.

## Paso 1 · El router en la raíz

```tsx
// main.tsx
import { BrowserRouter } from 'react-router'

<BrowserRouter>
  <CartProvider>
    <App />
  </CartProvider>
</BrowserRouter>
```

`BrowserRouter` usa la API History del navegador (`/orders/7`, URLs limpias).

(React Router 7 también ofrece un modo *framework* con carga de datos, SSR y rutas por archivos,
heredado de Remix. Aquí usamos el modo **declarativo**, el más simple, porque los datos los trae
Apollo.)

## Paso 2 · Declarar rutas anidadas

```tsx
export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>                         {/* ruta "de diseño" sin path */}
        <Route index element={<CatalogPage />} />          {/* "/" */}
        <Route path="cart" element={<CartPage />} />
        <Route path="orders" element={<OrdersPage />} />
        <Route path="orders/:id" element={<OrderDetailPage />} />   {/* parámetro */}
        <Route path="inbox" element={<InboxPage />} />
        <Route path="admin" element={<AdminPage />} />
        <Route path="*" element={<p>Página no encontrada.</p>} />   {/* comodín */}
      </Route>
    </Routes>
  )
}
```

| Pieza | Significado |
|---|---|
| Ruta padre sin `path` con `element={<Layout />}` | Envuelve a todas las hijas: cabecera y navegación comunes |
| `index` | La ruta por defecto del padre (`/`) |
| `:id` | Segmento dinámico; se lee con `useParams()` |
| `*` | Cualquier ruta no reconocida |

## Paso 3 · `<Outlet />`: dónde se pinta la hija

```tsx
export function Layout() {
  return (
    <>
      <header className="topbar">
        <nav>
          <NavLink to="/" end>Catálogo</NavLink>
          <NavLink to="/cart">Carrito ({cartCount(lines)})</NavLink>
          <NavLink to="/orders">Mis pedidos</NavLink>
          ...
        </nav>
      </header>
      <main>
        <Outlet />                {/* ← aquí aparece CatalogPage, CartPage, etc. */}
      </main>
    </>
  )
}
```

- `NavLink` es un `Link` que agrega la clase `active` cuando la ruta coincide (el CSS la resalta).
- `end` en `/`: sin él, `/` estaría "activa" en todas las rutas (todas empiezan con `/`).
- ⚠️ Usa `Link`/`NavLink`, no `<a href>`: un `<a>` recarga la página completa y pierde el estado.

## Paso 4 · Leer parámetros y navegar por código

```tsx
// OrderDetailPage
const { id } = useParams()            // "/orders/7" → id = "7" (siempre string)

// CartPage, tras crear el pedido
const navigate = useNavigate()
navigate(`/orders/${order.id}`)       // ir al detalle, donde se ve el estado en vivo
```

Otros hooks útiles: `useLocation()` (URL actual), `useSearchParams()` (query string, por ejemplo
`?categoria=Audio`).

## La URL es estado

Poner información en la URL (`/orders/7`) en vez de en `useState` permite **compartir el enlace**,
recargar sin perder la pantalla y usar "atrás". Buen candidato: filtros y pestañas.

## En producción

Un servidor estático debe devolver `index.html` para **cualquier** ruta (`/orders/7` no existe como
archivo). Vite en desarrollo ya lo hace; en nginx: `try_files $uri /index.html;`.

## 🧪 Compruébalo

1. Navega por la tienda y usa atrás/adelante del navegador.
2. Abre http://localhost:5173/orders/999999 → "El pedido 999999 no existe" (el gateway devuelve `null`).
3. Abre http://localhost:5173/nada → "Página no encontrada", dentro del Layout.

---

⬅️ [Estado global](04-estado-global-context-reducer.md) · ➡️ [Apollo Client](06-apollo-client.md)
