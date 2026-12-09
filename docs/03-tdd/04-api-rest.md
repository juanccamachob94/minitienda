# TDD 4 · API REST (interna)

Estas APIs son **internas**: las consume el gateway (y order-service consume la de inventario). El
navegador nunca las llama directamente. Todas devuelven JSON y, en caso de error, un
**ProblemDetail** (RFC 9457):

```json
{ "type": "about:blank", "title": "Bad Request", "status": 400, "detail": "items[0].quantity: debe ser mayor que 0", "instance": "/api/orders" }
```

## 4.1 inventory-service (`:8082`)

### `GET /api/products`

Devuelve el catálogo completo, o solo los SKU pedidos con `?sku=A&sku=B` (lo usa el gateway para
resolver productos en lote).

```bash
curl -s 'localhost:8082/api/products?sku=KB-001&sku=MS-001'
```

```json
[
  { "sku": "KB-001", "name": "Teclado mecánico", "description": "Switches rojos, distribución en español",
    "category": "Periféricos", "price": 1299, "available": 50, "reserved": 0 },
  { "sku": "MS-001", "name": "Mouse inalámbrico", "description": "...", "category": "Periféricos",
    "price": 649, "available": 80, "reserved": 0 }
]
```

Los SKU inexistentes simplemente no aparecen (no es un error).

### `GET /api/products/{sku}`

| Respuesta | Cuándo |
|---|---|
| 200 + producto | Existe |
| 404 `"El producto NOPE no existe"` | No existe |

### `POST /api/products/{sku}/restock`

```bash
curl -s -X POST localhost:8082/api/products/LTD-001/restock \
     -H 'content-type: application/json' -d '{"quantity": 5}'
```

| Respuesta | Cuándo |
|---|---|
| 200 + producto actualizado | OK |
| 400 `"quantity: debe ser mayor que 0"` | Validación (`@Positive`, `@Max(10000)`) |
| 404 `"El producto NOPE no existe"` | `ORA-20102` |

## 4.2 order-service (`:8081`)

### `POST /api/orders`

```bash
curl -s -X POST localhost:8081/api/orders -H 'content-type: application/json' -d '{
  "customerEmail": "ana@test.com",
  "items": [ { "sku": "KB-001", "quantity": 2 }, { "sku": "MS-001", "quantity": 1 } ]
}'
```

Respuesta **201 Created** con cabecera `Location: /api/orders/{id}`:

```json
{
  "id": 3, "customerEmail": "ana@test.com", "status": "PENDING", "statusReason": null,
  "total": 3247, "createdAt": "2026-12-08T05:57:27.202843Z", "updatedAt": "2026-12-08T05:57:27.202843Z",
  "items": [
    { "sku": "KB-001", "quantity": 2, "unitPrice": 1299, "lineTotal": 2598 },
    { "sku": "MS-001", "quantity": 1, "unitPrice": 649, "lineTotal": 649 }
  ]
}
```

| Respuesta | Cuándo | Origen |
|---|---|---|
| 400 `"customerEmail: debe ser una dirección de correo electrónico con formato correcto"` | Bean Validation | `@Valid` |
| 400 `"Productos inexistentes: XYZ"` | Algún SKU no está en el catálogo | `OrderService` |
| 400 `"El pedido repite un SKU"` | SKU duplicado | `ORA-20001` |
| 503 `"No se pudo consultar el inventario"` | inventory-service no responde | `InventoryClient` |

Reglas de validación: `customerEmail` obligatorio y con formato; `items` entre 1 y 20 líneas;
`sku` obligatorio; `quantity` entre 1 y 100.

⚠️ El estado puede venir **ya CONFIRMED** si el procesamiento asíncrono fue más rápido que la
lectura posterior. El cliente no debe asumir PENDING.

### `GET /api/orders?customerEmail=ana@test.com`

Lista los pedidos del cliente, del más reciente al más antiguo. Sin parámetro: los últimos 50.

### `GET /api/orders/{id}`

200 con el pedido, o 404 `"El pedido 99 no existe"`.

### `GET /api/reports/daily-sales?days=7`

```json
[ { "day": "2026-12-08", "orders": 5, "revenue": 20041.00 } ]
```

`days` se acota entre 1 y 90. Solo cuenta pedidos **CONFIRMED**.

## 4.3 notification-service (`:8083`)

### `GET /api/notifications?customerEmail=ana@test.com`

```json
[
  { "id": "6b7c…", "orderId": 21, "customerEmail": "ana@test.com",
    "subject": "¡Tu pedido #21 está confirmado!", "body": "Apartamos tus productos…", "sentAt": "2026-12-08T06:05:01Z" }
]
```

Más recientes primero; máximo 200 en memoria.

## 4.4 Endpoints de Actuator (todos los servicios)

| Endpoint | Qué muestra |
|---|---|
| `/actuator/health` | `{"status":"UP"}` + componentes (db, kafka, diskSpace…). Lo usa el healthcheck de Docker |
| `/actuator/info` | Información de la app |
| `/actuator/flyway` | Migraciones aplicadas (servicios con base) |
| `/actuator/metrics` | Lista de métricas; `/actuator/metrics/http.server.requests` para una en concreto |

---

⬅️ [3 · Contratos de eventos](03-contratos-de-eventos.md) · ➡️ [5 · API GraphQL](05-api-graphql.md)
