# GraphQL 5 · Manejo de errores

## Dos clases de errores

| Clase | Cuándo ocurre | Ejemplo | Se ejecuta algo |
|---|---|---|---|
| **De validación** | Antes de ejecutar: la consulta no respeta el esquema | `products { color }`, `restock(quantity: "x")` | No |
| **De ejecución** | Un resolver lanza una excepción | Servicio caído, producto inexistente | Sí, parcialmente |

```json
{
  "errors": [{
    "message": "Validation error (FieldUndefined@[products/color]) : Field 'color' in type 'Product' is undefined",
    "locations": [{ "line": 1, "column": 20 }],
    "extensions": { "classification": "ValidationError" }
  }]
}
```

## Errores de ejecución y datos parciales

```graphql
query {
  products { sku }
  notifications(customerEmail: "ana@test.com") { subject }
}
```

Si notification-service está caído:

```json
{
  "errors": [{ "message": "Un servicio interno no está disponible, intenta de nuevo",
               "path": ["notifications"], "extensions": { "classification": "INTERNAL_ERROR" } }],
  "data": { "products": [ { "sku": "HDD-4TB" }, ... ], "notifications": null }
}
```

Los productos llegan igual. `path` indica **qué campo** falló. (Si `notifications` fuera `!` en
toda la cadena hasta la raíz, `data` sería `null`: ver propagación de nulos en el
[capítulo 2](02-esquema-sdl.md).)

## Traducir excepciones: `DataFetcherExceptionResolverAdapter`

Por defecto, una excepción no controlada se convierte en `INTERNAL_ERROR` con un mensaje genérico,
**sin filtrar detalles internos**. Para dar mensajes útiles:

```java
@Component
public class GraphQlErrorResolver extends DataFetcherExceptionResolverAdapter {

    @Override
    protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
        if (ex instanceof RemoteServiceException remote) {
            ErrorType type = switch (remote.status()) {
                case 400, 409, 422 -> ErrorType.BAD_REQUEST;
                case 404 -> ErrorType.NOT_FOUND;
                default -> ErrorType.INTERNAL_ERROR;
            };
            return GraphqlErrorBuilder.newError(env)          // env aporta path y location
                    .errorType(type)
                    .message(remote.getMessage())
                    .extensions(Map.of("service", remote.service(), "httpStatus", remote.status()))
                    .build();
        }
        if (ex instanceof ResourceAccessException) {          // conexión rechazada, timeout
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.INTERNAL_ERROR)
                    .message("Un servicio interno no está disponible, intenta de nuevo")
                    .build();
        }
        return null;                                          // null = manejo por defecto
    }
}
```

| Elemento | Qué es |
|---|---|
| `ErrorType` | Clasificación estándar de Spring: `BAD_REQUEST`, `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `INTERNAL_ERROR` |
| `extensions` | Mapa libre para datos extra. El cliente puede leerlos (código de error, servicio) |
| `message` | Lo que verá el usuario. **Nunca** un stack trace ni un `ORA-…` |

Registrarlo como `@Component` basta: Spring lo detecta.

## El recorrido completo de un error

Ver el diagrama en [TDD 7](../../03-tdd/07-errores-y-resiliencia.md): Oracle → `ORA-20001` →
`InvalidOrderException` → ProblemDetail 400 → `RemoteServiceException` → error GraphQL
`BAD_REQUEST` → Apollo → mensaje en pantalla.

## En el cliente (Apollo)

```ts
import { CombinedGraphQLErrors } from '@apollo/client'

export function errorMessage(error: unknown): string {
  if (CombinedGraphQLErrors.is(error)) {
    return error.errors.map((e) => e.message).join(' · ')
  }
  if (error instanceof Error) {
    return `Error de red: ${error.message}`
  }
  return 'Error desconocido'
}
```

Apollo 4 distingue errores **GraphQL** (`CombinedGraphQLErrors`: el servidor respondió con
`errors`) de errores de **red** (el servidor no respondió). Ver [React 6](../06-react/06-apollo-client.md).

## Errores de negocio como datos (alternativa)

Otra escuela modela los errores esperables **en el esquema**:

```graphql
union PlaceOrderResult = Order | InvalidOrder | OutOfStock

type InvalidOrder { message: String! fields: [String!]! }
```

El cliente usa `... on InvalidOrder { message }`. Ventaja: los errores quedan tipados y
documentados. Costo: más esquema. MiniTienda usa `errors` + `classification` por simplicidad.

## 🧪 Compruébalo

En GraphiQL:

```graphql
mutation { placeOrder(input: {customerEmail: "ana@test.com", items: [{sku: "NOPE", quantity: 1}]}) { id } }
mutation { placeOrder(input: {customerEmail: "no-es-email", items: [{sku: "KB-001", quantity: 1}]}) { id } }
mutation { restock(sku: "NOPE", quantity: 1) { sku } }
query { products { color } }
```

Observa `classification`, `service` y `httpStatus` en cada caso. Luego
`docker compose stop notification-service` y consulta `notifications`.

---

⬅️ [N + 1 y @BatchMapping](04-n-mas-1-y-batchmapping.md) · ➡️ [Suscripciones](06-suscripciones.md)
