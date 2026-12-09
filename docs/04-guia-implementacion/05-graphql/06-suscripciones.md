# GraphQL 6 · Suscripciones: tiempo real de Kafka al navegador

## El flujo completo

```mermaid
flowchart LR
    O[order-service] -->|OrderStatusChanged| K[(Kafka<br/>shop.orders.status-changed)]
    K -->|"@KafkaListener<br/>grupo único por instancia"| B["OrderStatusBroadcaster<br/>Sinks.Many (multicast)"]
    B -->|Flux| S1["suscripción<br/>orderId = 7"]
    B -->|Flux| S2["suscripción<br/>sin filtro (admin)"]
    S1 -->|WebSocket| W1[Navegador de Ana]
    S2 -->|WebSocket| W2[Navegador del admin]
```

## 1. El transporte: WebSocket y `graphql-transport-ws`

Una query es petición → respuesta. Una suscripción es petición → **muchas** respuestas mientras
la conexión siga abierta. HTTP normal no sirve; se usa WebSocket con el protocolo
**graphql-transport-ws** (implementado por la librería `graphql-ws` en el navegador):

```text
cliente → connection_init
servidor → connection_ack
cliente → subscribe { id: "1", query: "subscription { orderStatusChanged(orderId: 7) { status } }" }
servidor → next { id: "1", payload: { data: { orderStatusChanged: { status: "CONFIRMED" } } } }
servidor → next ...
cliente → complete { id: "1" }          (al desmontar el componente)
```

En Spring basta con `spring-boot-starter-websocket` y `spring.graphql.websocket.path: /graphql`.

## 2. De Kafka a un `Flux`: `Sinks.Many`

```java
@Component
public class OrderStatusBroadcaster {

    private final Sinks.Many<OrderStatusChangedEvent> sink = Sinks.many().multicast().directBestEffort();

    @KafkaListener(topics = "${app.topics.order-status-changed}", groupId = "graphql-gateway-${random.uuid}")
    public void onStatusChanged(OrderStatusChangedEvent event) {
        log.debug("Pedido {} -> {} (a {} suscriptores)", event.orderId(), event.status(), sink.currentSubscriberCount());
        sink.tryEmitNext(event);
    }

    public Flux<OrderStatusChangedEvent> stream() {
        return sink.asFlux();
    }
}
```

| Pieza | Significado |
|---|---|
| `Flux<T>` (Reactor) | Un flujo asíncrono de 0..N elementos. Lo que devuelve una suscripción |
| `Sinks.Many` | Un "altavoz": tú empujas elementos con `tryEmitNext`, y los `Flux` suscritos los reciben |
| `multicast()` | Cada elemento va a **todos** los suscriptores actuales |
| `directBestEffort()` | Si un suscriptor va lento, **se le saltan** elementos en vez de frenar a los demás. Sin buffer: quien no está suscrito en ese momento no recibe nada |
| `groupId = ...${random.uuid}` | Cada instancia del gateway es su propio grupo → recibe **todos** los eventos (ver [Kafka 4](../04-kafka/04-consumidor.md)) |
| `auto-offset-reset: latest` | Un gateway nuevo no repasa el historial: solo lo que pasa desde ahora |

Alternativas de `Sinks`: `replay().limit(n)` (los nuevos suscriptores reciben los últimos n),
`multicast().onBackpressureBuffer()` (con buffer).

## 3. El resolver de la suscripción

```java
@Controller
public class OrderStatusSubscriptionController {

    @SubscriptionMapping
    public Flux<OrderStatusChangedEvent> orderStatusChanged(@Argument Long orderId) {
        return broadcaster.stream()
                .filter(event -> orderId == null || event.orderId() == orderId);
    }
}
```

- Devuelve un `Flux`: cada elemento se convierte en un mensaje `next`, aplicando la **selección de
  campos** del cliente como en cualquier query.
- `Long` (no `long`) porque `orderId` es opcional: sin él, el panel de administración recibe todo.
- Cuando el cliente se desconecta, Spring **cancela** la suscripción al `Flux`; el sink deja de
  enviarle.

## 4. Seguridad: el origen del WebSocket

```yaml
spring:
  graphql:
    cors:
      allowed-origins: ${ALLOWED_ORIGINS:http://localhost:5173}
```

Los navegadores envían la cabecera `Origin` en el *handshake* del WebSocket, y Spring lo rechaza
con **403** si el origen no está permitido. Sin esta línea, la tienda (servida desde `:5173`) no
podía suscribirse, mientras que las pruebas con Node (que no envía `Origin`) sí funcionaban. Ver
[problemas reales](../../05-practica/03-problemas-reales.md).

## 5. Limitación clave: la suscripción solo ve el futuro

Si el pedido se confirma **antes** de que el navegador abra la suscripción (algo frecuente: tarda
~1 s), el evento se emite a cero suscriptores y se pierde **para esa pantalla**. Por eso el
frontend combina suscripción + consulta del estado actual + polling mientras esté `PENDING`
([TDD 6.6](../../03-tdd/06-flujos.md), [React 7](../06-react/07-tiempo-real.md)).

## 6. Escalar a varias instancias

```mermaid
flowchart LR
    K[(Kafka)] --> G1["gateway-1<br/>grupo uuid-a"]
    K --> G2["gateway-2<br/>grupo uuid-b"]
    G1 -->|WS| A[Ana]
    G2 -->|WS| B[Beto]
```

Cada instancia recibe todos los eventos y los entrega a **sus** conexiones. Sin un broker externo
(Redis pub/sub, etc.) gracias a que Kafka ya hace de bus. Inconveniente: grupos "huérfanos" en
Kafka al reiniciar (expiran solos según `offsets.retention.minutes`).

## 🧪 Compruébalo

1. GraphiQL (http://localhost:8080/graphiql): ejecuta `subscription { orderStatusChanged { orderId previousStatus status reason } }`.
   GraphiQL queda "escuchando".
2. Crea pedidos en la tienda: los cambios aparecen en GraphiQL en tiempo real.
3. `make logs graphql-gateway`: `Pedido 26 -> CONFIRMED (a 1 suscriptores)`. Abre otra pestaña
   con otra suscripción y verás `a 2 suscriptores`.
4. Prueba el rechazo de origen:

```bash
curl -s -o /dev/null -w '%{http_code}\n' -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' \
  -H 'Sec-WebSocket-Protocol: graphql-transport-ws' -H 'Origin: http://evil.example' \
  http://localhost:8080/graphql
# 403
```

Con `Origin: http://localhost:5173`, la respuesta es `101` (Switching Protocols).

## ✅ Checklist de GraphQL

- [ ] Explicas query/mutation/subscription y por qué el cliente elige los campos.
- [ ] Lees y escribes SDL: tipos, inputs, enums, `!`, listas.
- [ ] Conectas campos con `@QueryMapping`, `@MutationMapping`, `@SchemaMapping`.
- [ ] Detectas y resuelves un N + 1 con `@BatchMapping`.
- [ ] Traduces excepciones a errores GraphQL útiles y seguros.
- [ ] Explicas cómo llega un evento de Kafka al navegador y la limitación "solo el futuro".

---

⬅️ [Errores](05-errores.md) · ➡️ [React: fundamentos](../06-react/01-fundamentos.md)
