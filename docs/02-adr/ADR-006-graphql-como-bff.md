# ADR-006 · GraphQL como Backend For Frontend, con suscripciones

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- La pantalla "Mis pedidos" necesita datos de **dos servicios**: los pedidos (order-service) y el
  nombre actual de cada producto (inventory-service). Con REST, el navegador haría 1 + N llamadas
  o habría que crear un endpoint especial para esa pantalla.
- Cada pantalla necesita campos distintos del mismo objeto.
- HU-05 y HU-10 piden ver cambios **en vivo**, empujados por el servidor.
- No queremos que el navegador conozca las URLs internas de cada microservicio.

## Decisión

1. Crearemos un servicio **graphql-gateway** con **Spring for GraphQL**, que actúa como **BFF**
   (*Backend For Frontend*): una única API pensada para la interfaz.
2. Enfoque **schema-first**: el contrato está en `schema.graphqls` y el código se conecta a él.
3. El gateway **no tiene base de datos**: llama por REST (`RestClient`) a los servicios.
4. `OrderItem.product` se resuelve con **`@BatchMapping`** para evitar el problema N+1.
5. **Suscripciones GraphQL sobre WebSocket** (protocolo `graphql-transport-ws`): el gateway consume
   `shop.orders.status-changed` y lo reenvía a los navegadores suscritos. Cada instancia del
   gateway usa un **grupo de consumo propio** (con UUID) para recibir todos los eventos.
6. Los errores de los servicios se traducen a errores GraphQL con `classification`
   (`BAD_REQUEST`, `NOT_FOUND`, `INTERNAL_ERROR`).
7. Hilos virtuales de Java 21 activados: el gateway pasa casi todo su tiempo esperando la red.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **REST directo desde el navegador a cada servicio** | Expone la topología interna, obliga a configurar CORS en todos y multiplica las llamadas. |
| **BFF REST** (endpoints a medida por pantalla) | Funciona, pero cada cambio de pantalla requiere cambiar el backend. GraphQL deja que la pantalla pida lo que necesita. |
| **GraphQL en cada microservicio + federación (Apollo Federation)** | Lo correcto en organizaciones grandes con muchos equipos. Demasiada complejidad aquí. |
| **Server-Sent Events o polling para el tiempo real** | SSE es más simple que WebSocket y sería válido. Se eligió WebSocket porque las suscripciones son parte del estándar GraphQL. El polling se usa a propósito en la bandeja de correos para comparar. |

## Consecuencias

**Positivas**
- Una sola petición por pantalla; el frontend pide exactamente los campos que usa.
- El esquema es documentación viva y se explora en GraphiQL.
- El tiempo real se integra en el mismo cliente (Apollo).

**Negativas**
- Una pieza más que mantener, y un salto de red extra.
- Cachear en HTTP es más difícil (todo es POST a `/graphql`); se cachea en el cliente (Apollo).
- Riesgo de consultas muy costosas (profundas): en producción se limitaría la profundidad/complejidad.
- WebSocket exige configurar los orígenes permitidos (`spring.graphql.cors.allowed-origins`):
  sin eso, Spring rechaza el *handshake* con 403 (ver [Problemas reales](../05-practica/03-problemas-reales.md)).

---

⬅️ [ADR-005](ADR-005-idempotencia-y-dlt.md) · ➡️ [ADR-007](ADR-007-react-vite-apollo.md)
