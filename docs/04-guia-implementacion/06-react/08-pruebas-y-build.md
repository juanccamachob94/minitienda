# React 8 · Pruebas, lint y build

## 1. Pruebas con Vitest

```json
"scripts": { "test": "vitest run" }
```

Vitest usa la configuración de Vite (TypeScript, alias) sin pasos extra, y su API es compatible con
Jest (`describe`, `it`, `expect`).

```ts
import { describe, expect, it } from 'vitest'
import { cartReducer, cartTotal, type CartState } from './cartReducer'

describe('cartReducer', () => {
  const teclado = { sku: 'KB-001', name: 'Teclado', price: 100 }

  it('agrega un producto nuevo con cantidad 1', () => {
    expect(cartReducer([], { type: 'add', product: teclado })).toEqual([{ ...teclado, quantity: 1 }])
  })

  it('no modifica el estado original (inmutabilidad)', () => {
    const original: CartState = [{ ...teclado, quantity: 1 }]
    cartReducer(original, { type: 'setQuantity', sku: 'KB-001', quantity: 5 })
    expect(original[0].quantity).toBe(1)
  })

  it('calcula el total', () => {
    expect(cartTotal([{ ...teclado, quantity: 3 }])).toBe(300)
  })
})
```

```bash
npm test                 # una vez
npx vitest               # modo observación: re-ejecuta al guardar
```

💡 Esto es posible porque la lógica del carrito es una **función pura** separada de los
componentes. Diseñar para que la lógica importante no dependa de React es la mejor estrategia de
pruebas en frontend.

### El siguiente nivel (no incluido)

| Herramienta | Para |
|---|---|
| **React Testing Library** + `jsdom` | Renderizar componentes y probarlos como un usuario (`getByRole('button', { name: 'Agregar' })`) |
| `MockedProvider` de Apollo | Simular respuestas GraphQL en pruebas de componentes |
| **MSW** (Mock Service Worker) | Interceptar peticiones de red en pruebas y en desarrollo |
| **Playwright** | Pruebas de punta a punta en un navegador real |

Ejemplo de cómo se vería una prueba de componente (requiere instalar `@testing-library/react` y
`jsdom`):

```tsx
it('deshabilita "Agregar" si el producto está agotado', () => {
  render(<ProductCard product={{ ...teclado, available: 0 }} inCart={0} onAdd={() => {}} />)
  expect(screen.getByRole('button')).toBeDisabled()
})
```

## 2. Lint con oxlint

```bash
npm run lint
```

oxlint (del proyecto Oxc, escrito en Rust) es un linter muy rápido compatible con buena parte de
las reglas de ESLint, incluidas las de React y los hooks. Detecta variables sin usar, errores
comunes y malas prácticas.

## 3. Comprobación de tipos y build

```bash
npm run build            # = tsc -b && vite build
```

1. `tsc -b` comprueba **todos** los tipos (Vite en desarrollo **no** lo hace: solo elimina los tipos
   para ir rápido). Un build verde es tu primera "prueba".
2. `vite build` genera `dist/`: HTML, JS y CSS minificados con nombres con *hash* (`index-a1b2c3.js`)
   para caché de larga duración.

```bash
npm run preview          # sirve dist/ en http://localhost:4173 (sin proxy al gateway)
```

## 4. Imagen de producción (referencia)

```dockerfile
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
# nginx.conf con: try_files $uri /index.html;  y  location /graphql { proxy_pass ...; proxy_http_version 1.1; Upgrade/Connection para WS }
```

En producción no hay Vite: archivos estáticos + un proxy inverso (o un CDN) que reenvíe `/graphql`
al gateway, incluidas las cabeceras de *upgrade* del WebSocket.

## ✅ Checklist de React

- [ ] Explicas "UI = f(estado)", props de solo lectura y por qué `key` en listas.
- [ ] Usas `useState` (con forma funcional), `useEffect` (con limpieza) y `useMemo` con criterio.
- [ ] Escribes un hook propio.
- [ ] Separas estado del servidor (Apollo) de estado del cliente (Context + reducer).
- [ ] Escribes un reducer puro e inmutable con acciones tipadas y lo pruebas.
- [ ] Configuras rutas anidadas con `Outlet`, parámetros y navegación por código.
- [ ] Usas `useQuery`, `useMutation`, `useSubscription`, `fetchPolicy` y entiendes la caché normalizada.
- [ ] Explicas la carrera de la suscripción y cómo se resuelve.

---

⬅️ [Tiempo real](07-tiempo-real.md) · ➡️ Siguiente parte: [Práctica: recorrido guiado](../../05-practica/01-recorrido-guiado.md)
