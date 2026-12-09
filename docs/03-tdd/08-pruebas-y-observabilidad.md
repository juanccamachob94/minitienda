# TDD 8 · Pruebas y observabilidad

## 8.1 Pirámide de pruebas del proyecto

```mermaid
flowchart TB
    E2E["🔺 Punta a punta<br/>make smoke (bash + GraphQL contra todo el sistema)"]
    INT["🔶 Rebanadas (slices)<br/>@WebMvcTest · @GraphQlTest"]
    UNIT["🟩 Unitarias<br/>Mockito · JUnit · Vitest"]
    PLSQL["🟦 PL/SQL<br/>bloques anónimos en SQL*Plus"]
    E2E --> INT --> UNIT
    INT --- PLSQL
```

| Nivel | Qué prueba | Velocidad | Ejemplo en el proyecto |
|---|---|---|---|
| Unitaria | Una clase sola, con dependencias simuladas | ms | `OrderServiceTest`: el precio sale del catálogo, no del cliente |
| Unitaria pura | Lógica sin frameworks | ms | `cartReducer.test.ts`, `OrderNotificationListenerTest` |
| Slice web | Controlador + validación + manejo de errores, sin base | ~1 s | `OrderControllerTest`, `ProductControllerTest` |
| Slice GraphQL | Esquema + controladores GraphQL, sin HTTP | ~1 s | `OrderGraphQlControllerTest`: verifica que `@BatchMapping` hace **una** llamada |
| PL/SQL | Paquetes contra Oracle real | s | Bloques de la [guía de PL/SQL](../04-guia-implementacion/03-plsql-oracle/09-construir-los-esquemas.md) |
| Punta a punta | Todo el sistema real | ~10 s | `docker-dev/scripts/smoke-test.sh` |

### Cómo ejecutarlas

```bash
cd docker-dev
make test          # pruebas Java de los 4 servicios (en un contenedor con Maven)
make smoke         # punta a punta (requiere make up)

cd ../store-web
npm test           # Vitest
npm run lint       # oxlint
npm run build      # compila TypeScript: también es una prueba
```

En el IDE: `./mvnw test` dentro de cada servicio.

### Qué falta (siguientes pasos profesionales)

- **Testcontainers**: levantar Oracle y Kafka reales desde las pruebas JUnit (`@ServiceConnection`).
  Aquí se omitió por memoria (Oracle ~2 GB por prueba).
- **utPLSQL**: framework de pruebas unitarias para PL/SQL.
- **Pruebas de contrato** (Spring Cloud Contract / Pact) para los eventos.
- **React Testing Library** para componentes y **Playwright** para el navegador.

## 8.2 Observabilidad

### Logs

| Qué buscar | Comando |
|---|---|
| Todo el flujo de un pedido | `make logs order-service inventory-service notification-service` y busca el id |
| Publicaciones del outbox | `make logs order-service` → `Outbox 4 -> OrderStatusChanged [shop.orders.status-changed-2@0] pedido 2` |
| En qué partición/offset cayó un mensaje | `inventory-service`: `Pedido 9001 recibido (partición 0, offset 0)` |
| Hilos de consumo en paralelo | `notification-service` (DEBUG): `[hilo ...-C-1 | partición 2]` |
| Cuántos navegadores escuchan | `graphql-gateway` (DEBUG): `Pedido 26 -> CONFIRMED (a 1 suscriptores)` |

Formato de cada línea de Spring Boot: `fecha nivel pid --- [app] [hilo] logger : mensaje`.
El nivel de `com.minitienda` está en DEBUG en los `application.yml`.

### Salud

`/actuator/health` en cada servicio. Docker lo usa como healthcheck, y `make ps` muestra
`(healthy)`. Con la base caída, el estado pasa a `DOWN`.

### Kafka

- **Kafka UI** (http://localhost:8090): tópicos, mensajes con sus cabeceras, grupos y su **lag**
  (cuántos mensajes le faltan por leer a cada grupo).
- `make groups`: lo mismo por consola.
- Un lag que crece = un consumidor caído o lento. Un mensaje en `*-dlt` = algo que requiere atención.

### Base de datos

```sql
-- ¿Hay eventos atascados en el outbox?
SELECT COUNT(*) FROM outbox WHERE published_at IS NULL;

-- Historial de un pedido
SELECT old_status, new_status, changed_at FROM order_status_history WHERE order_id = 7 ORDER BY id;

-- Movimientos de stock (esquema INVENTORY)
SELECT sku, delta_available, delta_reserved, moved_at FROM stock_movements ORDER BY id DESC FETCH FIRST 10 ROWS ONLY;
```

---

⬅️ [7 · Errores y resiliencia](07-errores-y-resiliencia.md) · ➡️ Siguiente parte: [Guía de implementación](../04-guia-implementacion/README.md)
