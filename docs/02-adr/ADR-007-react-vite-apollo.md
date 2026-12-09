# ADR-007 · React + Vite + Apollo Client en el frontend

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- Se necesita una interfaz que reaccione a datos que cambian (stock, estado del pedido).
- El backend expone GraphQL con queries, mutations y suscripciones.
- El objetivo es aprender React "de verdad", no un framework que oculte sus fundamentos.

## Decisión

| Necesidad | Elección | Motivo |
|---|---|---|
| Librería de UI | **React 19** con componentes funcionales y hooks | Estándar de la industria |
| Lenguaje | **TypeScript** | Errores en compilación en vez de en producción; autocompletado |
| Herramienta de build | **Vite** | Arranque instantáneo, recarga en caliente, proxy de desarrollo incluido |
| Cliente GraphQL | **Apollo Client 4** | Caché normalizada, hooks `useQuery`/`useMutation`/`useSubscription`, soporte de WebSocket |
| Navegación | **React Router** (modo declarativo) | Rutas en el cliente sin recargar |
| Estado del carrito | **Context + useReducer** (sin librerías) | Aprender el mecanismo base antes que Redux/Zustand |
| Estilos | CSS plano | Foco en React, no en el sistema de diseño |
| Pruebas | **Vitest** | Misma configuración que Vite |

- En desarrollo, el navegador habla solo con Vite (`localhost:5173`); Vite reenvía `/graphql`
  (HTTP y WebSocket) al gateway. Así no hay CORS en HTTP y el frontend no conoce URLs internas.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Next.js** | Excelente, pero agrega renderizado en servidor, rutas por archivos y Server Components: conceptos extra que ocultan los fundamentos. Es el paso natural después de este curso. |
| **Create React App** | Abandonado. |
| **Redux Toolkit / Zustand** | Innecesarios con este tamaño: Apollo ya guarda el estado del servidor y el carrito cabe en un reducer. |
| **urql / fetch manual** | urql es más ligero; fetch manual no tiene caché ni suscripciones. Apollo es el más usado. |

## Consecuencias

**Positivas**: ciclo de desarrollo muy rápido; caché normalizada que actualiza todas las pantallas
tras una mutación; tipado de punta a punta (manual en esta versión).

**Negativas**: los tipos TypeScript se escriben a mano y pueden desincronizarse del esquema (en
proyectos reales se generan con GraphQL Code Generator); Apollo es pesado (~150 KB gzip en total).

---

⬅️ [ADR-006](ADR-006-graphql-como-bff.md) · ➡️ [ADR-008](ADR-008-flyway.md)
