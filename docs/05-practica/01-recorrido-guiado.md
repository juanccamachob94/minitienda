# Práctica 1 · Recorrido guiado: sigue un pedido por todo el sistema

**Duración**: 30–45 minutos. **Objetivo**: ver con tus propios ojos cada pieza del sistema
funcionando, antes (o después) de leer las guías.

## Preparación

```bash
cd docker-dev
cp -n .env.example .env
make clean && make up      # ~2 min la primera vez
make smoke                 # debe terminar con "Todo OK ✅"
```

Abre estas ventanas lado a lado:

| Ventana | Qué |
|---|---|
| Terminal A | `make logs order-service inventory-service notification-service graphql-gateway` |
| Navegador 1 | http://localhost:5173 (la tienda) |
| Navegador 2 | http://localhost:5173/admin (panel con eventos en vivo) |
| Navegador 3 | http://localhost:8090 (Kafka UI) |
| Terminal B | `make sql-orders` |
| Terminal C | `make sql-inventory` |

## Parada 1 · El catálogo (GraphQL → REST → vista Oracle)

1. En la tienda, mira el catálogo. Abre DevTools → *Network* → la petición `graphql`:
   `operationName: "Products"`, y la respuesta trae **solo** los campos pedidos.
2. Fíjate en `LTD-001`: badge **Agotado** (`stockStatus` calculado en el gateway, no existe en la base).
3. En la terminal C:

   ```sql
   SELECT text FROM user_views WHERE view_name = 'V_CATALOG';
   ```

   Es lo que realmente consulta inventory-service.

📚 [GraphQL 3](../04-guia-implementacion/05-graphql/03-spring-for-graphql.md) · [PL/SQL 6](../04-guia-implementacion/03-plsql-oracle/06-triggers-vistas-identity.md)

## Parada 2 · El carrito (React, sin servidor)

1. Agrega 2 teclados y 1 mouse. El contador de la cabecera cambia: Context + useReducer.
2. DevTools → *Application* → *Local Storage* → `minitienda.cart`: el carrito persiste.
3. Recarga la página: sigue ahí. No hubo **ninguna** petición al servidor.

📚 [React 4](../04-guia-implementacion/06-react/04-estado-global-context-reducer.md)

## Parada 3 · Confirmar el pedido (el viaje completo)

Pulsa **Confirmar pedido** y mira la terminal A. Verás, en este orden aproximado:

```text
order-service         Pedido 1 creado para ana@test.com (2 líneas)
order-service         Outbox 1 -> OrderCreated [shop.orders.created-2@0] pedido 1
inventory-service     Pedido 1 recibido (partición 2, offset 0)
inventory-service     Resultado RESERVED del pedido 1 publicado en shop.inventory.results-2@0
notification-service  📧 a ana@test.com: Recibimos tu pedido #1
order-service         Pedido 1 -> CONFIRMED
order-service         Outbox 2 -> OrderStatusChanged [shop.orders.status-changed-2@0] pedido 1
notification-service  📧 a ana@test.com: ¡Tu pedido #1 está confirmado!
graphql-gateway       Pedido 1 -> CONFIRMED (a 1 suscriptores)
```

Observa:

- **Misma partición** (`-2`) en los tres tópicos: la clave es el id del pedido.
- inventory y notification reciben el **mismo** `OrderCreated`: grupos distintos (*fan-out*).
- El navegador 2 (admin) muestra el cambio **en vivo**.

📚 [TDD 6.1](../03-tdd/06-flujos.md)

## Parada 4 · Lo que quedó en Oracle

Terminal B (ORDERS):

```sql
SELECT id, status, total FROM orders ORDER BY id DESC FETCH FIRST 1 ROW ONLY;
SELECT sku, quantity, unit_price, line_total FROM order_items WHERE order_id = 1;     -- line_total: virtual
SELECT old_status, new_status, changed_at FROM order_status_history WHERE order_id = 1 ORDER BY id;  -- trigger
SELECT id, event_type, published_at FROM outbox ORDER BY id;                          -- outbox ya publicado
```

Terminal C (INVENTORY):

```sql
SELECT sku, available, reserved FROM stock WHERE sku IN ('KB-001', 'MS-001');
SELECT * FROM reservations;                                   -- la marca de idempotencia
SELECT sku, delta_available, delta_reserved FROM stock_movements ORDER BY id;   -- trigger
```

📚 [TDD 2](../03-tdd/02-modelo-de-datos.md)

## Parada 5 · Kafka por dentro

Kafka UI → *Topics* → `shop.orders.created` → *Messages*: clave `1`, valor JSON generado por
Oracle (`JSON_OBJECT`), cabecera `eventType: OrderCreated`.

*Consumers*: tres grupos con **lag 0**, más un grupo `graphql-gateway-<uuid>`.

```bash
make groups
```

📚 [Kafka 2](../04-guia-implementacion/04-kafka/02-cli-en-practica.md)

## Parada 6 · Un rechazo (todo o nada)

1. Agrega al carrito `LTD-001` (si está agotado, el botón está deshabilitado: reabastece 1 unidad
   en Admin) y además **3** monitores `MON-32` (solo hay 2: cambia la cantidad en el carrito).
2. Confirma. El pedido pasa a **Rechazado** con el motivo `Stock insuficiente para MON-32: pedidos 3, disponibles 2`.
3. Terminal C: `SELECT sku, available FROM stock WHERE sku IN ('LTD-001','MON-32');` —
   **nada** se descontó, ni siquiera `LTD-001`, que sí alcanzaba. Eso es `SAVEPOINT` + `ROLLBACK TO`.
4. Bandeja de **Correos**: "No pudimos completar tu pedido… Motivo: …".

📚 [PL/SQL 8](../04-guia-implementacion/03-plsql-oracle/08-transacciones-y-bloqueos.md)

## Parada 7 · Errores que viajan

En el carrito, pon cantidad **101** de algo y confirma: `items[0].quantity: debe ser menor que o
igual a 100`. Ese texto lo generó Bean Validation en order-service, viajó como ProblemDetail, el
gateway lo convirtió en error GraphQL y Apollo lo mostró.

📚 [TDD 7.1](../03-tdd/07-errores-y-resiliencia.md)

## Parada 8 · Un correo que rebota (DLT)

1. En la cabecera, cambia el email a `prueba@rebota.test` → **Usar**.
2. Crea un pedido cualquiera. Se confirma normalmente.
3. Terminal A: notification-service reintenta con 1 s, 2 s, 4 s y publica en la DLT.
4. `make consume TOPIC=shop.orders.created-dlt` o Kafka UI → el mensaje con sus cabeceras
   `kafka_dlt-exception-message`.

📚 [Kafka 5](../04-guia-implementacion/04-kafka/05-errores-reintentos-dlt.md)

## Parada 9 · Kafka caído, nada se pierde

```bash
docker compose stop kafka
```

1. Crea un pedido: se crea (**PENDING**) porque Oracle funciona.
2. Terminal A: `WARN No se pudo publicar el evento N del outbox` cada medio segundo.
3. Terminal B: `SELECT id, event_type, published_at FROM outbox WHERE published_at IS NULL;`

```bash
docker compose start kafka
```

4. En segundos: el outbox se vacía, el pedido pasa a CONFIRMED y la pantalla se actualiza.

📚 [Kafka 6](../04-guia-implementacion/04-kafka/06-garantias-idempotencia-outbox.md)

## Parada 10 · Un duplicado, cero efectos

Terminal B:

```sql
UPDATE outbox SET published_at = NULL
 WHERE id = (SELECT MAX(id) FROM outbox WHERE event_type = 'OrderCreated');
COMMIT;
```

Terminal A: `ya estaba procesado: se reenvía el resultado` (inventario), `evento duplicado ignorado`
(pedidos), `repetido: no se reenvía el correo` (notificaciones). El stock no cambió.

## Parada 11 · GraphiQL

http://localhost:8080/graphiql:

```graphql
query Todo($email: String!) {
  orders(customerEmail: $email) { id status total items { quantity product { name stockStatus } } }
  notifications(customerEmail: $email) { subject }
  dailySales { day orders revenue }
}
```

Variables: `{ "email": "ana@test.com" }`. Tres servicios, una petición. En el log del gateway:
`BatchMapping: N líneas -> 1 llamada a inventory`.

## ¿Y ahora?

- Si aún no leíste las guías, ya sabes **qué** hace cada pieza: ahora toca el **cómo**.
- Si ya las leíste: pasa a los [ejercicios](02-ejercicios.md).

---

⬅️ [React: pruebas y build](../04-guia-implementacion/06-react/08-pruebas-y-build.md) · ➡️ [Ejercicios](02-ejercicios.md)
