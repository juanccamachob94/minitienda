# React 2 · El proyecto con Vite y TypeScript

## Paso 1 · Crear el proyecto

```bash
npm create vite@latest store-web -- --template react-ts
cd store-web
npm install @apollo/client graphql graphql-ws rxjs react-router
npm install -D vitest
```

| Paquete | Para qué |
|---|---|
| `@apollo/client` | Cliente GraphQL con caché (Apollo 4) |
| `graphql` | Parser de GraphQL (lo requiere Apollo) |
| `graphql-ws` | Protocolo WebSocket para suscripciones |
| `rxjs` | Dependencia de Apollo 4 (usa *observables* internamente) |
| `react-router` | Rutas (v7: el paquete `react-router-dom` ya no hace falta) |
| `vitest` | Pruebas, con la misma configuración que Vite |

Se borraron del scaffold `App.css`, `assets/` y el ejemplo del contador.

## ¿Por qué Vite?

| | Vite | Create React App (obsoleto) / Webpack |
|---|---|---|
| Arranque en desarrollo | Instantáneo: sirve módulos ES nativos, sin empaquetar | Empaqueta todo antes de servir |
| Recarga al guardar (HMR) | Milisegundos, conservando el estado | Segundos |
| Build de producción | Optimizado (Rolldown) | Webpack |

## Paso 2 · `vite.config.ts`: el proxy

```ts
const gatewayUrl = process.env.GATEWAY_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/graphql': {
        target: gatewayUrl,
        changeOrigin: true,
        ws: true,                       // también el WebSocket
      },
    },
    watch: {
      usePolling: process.env.VITE_USE_POLLING === 'true',
    },
  },
})
```

```mermaid
flowchart LR
    B["Navegador<br/>localhost:5173"] -->|"/graphql (mismo origen)"| V[Vite dev server]
    V -->|proxy| G["graphql-gateway<br/>:8080 o graphql-gateway:8080"]
```

- El código del frontend usa la ruta relativa `/graphql`: **no conoce** la URL del backend.
- El navegador habla con su mismo origen → no hay CORS para HTTP.
- `GATEWAY_URL` cambia el destino: `localhost:8080` en tu Mac, `graphql-gateway:8080` en Docker.
- `usePolling`: en contenedores con carpetas montadas desde macOS, los eventos del sistema de
  archivos no siempre llegan; *polling* revisa los archivos periódicamente.

(El WebSocket proxeado conserva la cabecera `Origin: http://localhost:5173`, por eso el gateway
necesita `allowed-origins`.)

## Paso 3 · TypeScript para los datos de GraphQL

`src/graphql/types.ts` define interfaces que reflejan **lo que piden las consultas**:

```ts
export type StockStatus = 'IN_STOCK' | 'LOW_STOCK' | 'OUT_OF_STOCK'
export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'REJECTED'

export interface Product {
  sku: string
  name: string
  description: string | null
  category: string
  price: number
  available: number
  stockStatus: StockStatus
}
```

y se usan como genérico en los hooks: `useQuery<{ products: Product[] }>(PRODUCTS)`.

En un proyecto grande se **generan** a partir del esquema con GraphQL Code Generator
([ejercicio 9](../../05-practica/02-ejercicios.md)): así no pueden desincronizarse.

## Paso 4 · Ejecutar

```bash
npm run dev           # http://localhost:5173 (con el gateway en :8080)
npm run build         # tsc -b (verifica tipos) + vite build → dist/
npm run preview       # sirve dist/ para probar el build
npm test              # vitest run
npm run lint          # oxlint
```

## Paso 5 · En docker-dev (`Dockerfile.dev`)

```dockerfile
FROM node:22-alpine
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
EXPOSE 5173
CMD ["sh", "-c", "npm install --no-audit --no-fund && npm run dev -- --host 0.0.0.0"]
```

| Detalle | Por qué |
|---|---|
| Imagen de **desarrollo** (no de producción) | Corre Vite con recarga en caliente. En producción serían archivos estáticos en nginx o un CDN |
| `npm ci` | Instala exactamente lo del `package-lock.json` |
| `--host 0.0.0.0` | Vite escucha solo en `localhost` por defecto: dentro del contenedor, eso no es accesible desde fuera |
| `npm install` en el `CMD` | El volumen `store_web_node_modules` se pone al día si cambiaste `package.json` |
| Volumen para `node_modules` | Los binarios nativos de macOS no funcionan en el Linux del contenedor |

## Para recordar

- 💡 Vite: desarrollo instantáneo y proxy integrado.
- 💡 Rutas relativas + proxy = el frontend no conoce el backend.
- 💡 Tipos TS que reflejan las consultas, idealmente generados.

---

⬅️ [Fundamentos](01-fundamentos.md) · ➡️ [Hooks](03-hooks.md)
