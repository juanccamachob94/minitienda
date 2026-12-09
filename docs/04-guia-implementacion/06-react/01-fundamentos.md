# React 1 · Fundamentos

> Ya sabes JS/TS. Aquí va lo esencial de React 19 y el **modelo mental** correcto.

## La idea central: la UI es una función del estado

```text
UI = f(estado)
```

No manipulas el DOM ("agrega esta fila, cambia este texto"). Describes **cómo debe verse** la
pantalla para un estado dado, y cuando el estado cambia, React vuelve a ejecutar tu función y
actualiza solo lo que difiere.

```tsx
function Contador() {
  const [n, setN] = useState(0)                         // estado
  return <button onClick={() => setN(n + 1)}>Clics: {n}</button>   // UI derivada
}
```

## Componentes

Un componente es una **función** que recibe *props* y devuelve JSX. Nombre en `PascalCase`.

```tsx
interface ProductCardProps {
  product: Product
  inCart: number
  onAdd: (product: Product) => void      // el padre decide qué pasa al hacer clic
}

export function ProductCard({ product, inCart, onAdd }: ProductCardProps) {
  const soldOut = product.available === 0              // valores derivados: simples variables
  const limitReached = inCart >= product.available

  return (
    <article className="card">
      <h3>{product.name}</h3>
      <StockBadge status={product.stockStatus} />
      <button onClick={() => onAdd(product)} disabled={soldOut || limitReached}>
        {inCart > 0 ? `Agregar otro (${inCart})` : 'Agregar'}
      </button>
    </article>
  )
}
```

| Concepto | Regla |
|---|---|
| **Props** | Entradas del componente. **Solo lectura**: nunca las modifiques |
| **Datos hacia abajo, eventos hacia arriba** | El padre pasa datos (`product`) y funciones (`onAdd`); el hijo avisa llamándolas |
| **Componentes puros** | Mismo input → mismo JSX. Nada de efectos secundarios al renderizar |
| **Derivar en vez de guardar** | `soldOut` se calcula; no es estado. Guardar en el estado algo que se puede calcular es fuente de bugs |

`ProductCard` no sabe que existe un carrito: es **reutilizable** y fácil de probar.

## JSX en 6 reglas

```tsx
<div className="card">                          {/* 1. className, no class */}
  <p>{product.name}</p>                          {/* 2. {expresión} para insertar JS */}
  {soldOut && <span>Agotado</span>}              {/* 3. render condicional con && */}
  {loading ? <Spinner /> : <Lista />}            {/* 4. o con ternario */}
  {items.map((i) => <li key={i.sku}>{i.sku}</li>)}  {/* 5. listas con map + key */}
  <input value={v} onChange={(e) => setV(e.target.value)} />  {/* 6. eventos en camelCase */}
</div>
```

- JSX es azúcar para llamadas de función: `<p>{x}</p>` → `jsx('p', { children: x })`.
- Devuelve **un** elemento raíz; para varios sin envoltorio, usa un fragmento `<>…</>`.
- React escapa el texto insertado con `{}`: protege contra XSS.

### La `key` en las listas

```tsx
{products.map((product) => <ProductCard key={product.sku} ... />)}
```

La `key` le dice a React **qué elemento es cuál** entre renders. Debe ser estable y única entre
hermanos: un id, nunca el índice si la lista puede reordenarse (el estado interno de los
elementos se mezclaría).

## Renderizado: cuándo se vuelve a ejecutar un componente

1. Cuando cambia **su** estado (`setState`).
2. Cuando su **padre** se vuelve a renderizar.
3. Cuando cambia un **contexto** que usa.

Renderizar **no** es tocar el DOM: React compara el JSX nuevo con el anterior y aplica al DOM solo
las diferencias. Renderizar es barato; no optimices antes de medir.

## StrictMode

```tsx
<StrictMode>
  <App />
</StrictMode>
```

En **desarrollo**, React ejecuta dos veces los componentes y los efectos para detectar código
impuro o efectos sin limpieza. Si ves un `console.log` doble, es esto. En producción no ocurre.

## Mapa de la app

```text
main.tsx         StrictMode > ApolloProvider > BrowserRouter > CartProvider > App
App.tsx          CustomerContext + rutas
components/      Layout, ProductCard, StatusBadge, ErrorMessage      (presentación)
pages/           CatalogPage, CartPage, OrdersPage, OrderDetailPage, InboxPage, AdminPage
cart/            reducer, contexto, provider, hook                  (estado global)
hooks/           useLocalStorage, CustomerContext
apollo/          cliente GraphQL
graphql/         operaciones y tipos
utils/           formato de dinero/fechas, mensajes de error
```

## Para recordar

- 💡 UI = f(estado). Describes, no manipulas.
- 💡 Componentes puros; props de solo lectura; datos abajo, eventos arriba.
- 💡 Deriva lo que se pueda calcular.
- 💡 `key` estable en listas.

---

⬅️ [GraphQL: suscripciones](../05-graphql/06-suscripciones.md) · ➡️ [Proyecto con Vite](02-proyecto-vite.md)
