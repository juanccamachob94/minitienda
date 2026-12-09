# Spring Boot 7 · Llamar a otros servicios con RestClient

## Las opciones en Spring

| Cliente | Estilo | Estado |
|---|---|---|
| `RestTemplate` | Síncrono, API antigua | En mantenimiento |
| `WebClient` | Reactivo (`Mono`/`Flux`) | Para apps reactivas |
| **`RestClient`** | Síncrono, API fluida moderna | ✅ Recomendado para apps MVC |
| Interfaces `@HttpExchange` | Declarativo (como Feign), sobre RestClient | Opcional |

Con hilos virtuales (Java 21), el estilo síncrono ya no tiene la desventaja de "bloquear un hilo
caro", así que `RestClient` es la elección natural.

## Paso 1 · Un bean por servicio remoto

```java
@Configuration
public class HttpClientsConfig {

    @Bean
    RestClient inventoryRestClient(RestClient.Builder builder, AppProperties props) {
        return builder.baseUrl(props.inventoryUrl()).build();
    }
}
```

- `spring-boot-starter-restclient` autoconfigura un `RestClient.Builder` con Jackson, métricas y
  trazas. Siempre parte de ese *builder*, no de `RestClient.create()`.
- La URL viene de `app.inventory-url` → `${INVENTORY_URL:http://localhost:8082}`.

⚠️ El `RestClient.Builder` es **mutable**: si lo configuras y reutilizas, la configuración de un
cliente se filtra al siguiente. Cuando crees varios clientes, parte de `builder.clone()`. Así lo
hace el gateway, que tiene tres:

```java
@Bean
RestClient orderRestClient(RestClient.Builder builder, GatewayProperties props, JsonMapper json) {
    return configure(builder, props.services().orderUrl(), "order-service", json);
}
// configure(...) empieza con builder.clone()
```

## Paso 2 · Usarlo

```java
@Component
public class InventoryClient {

    private static final ParameterizedTypeReference<List<ProductInfo>> PRODUCT_LIST =
            new ParameterizedTypeReference<>() { };

    private final RestClient rest;

    public InventoryClient(RestClient inventoryRestClient) {   // el nombre del parámetro elige el bean
        this.rest = inventoryRestClient;
    }

    public List<ProductInfo> findBySkus(Collection<String> skus) {
        try {
            return rest.get()
                    .uri(uri -> uri.path("/api/products").queryParam("sku", skus).build())
                    .retrieve()               // 4xx/5xx -> excepción
                    .body(PRODUCT_LIST);      // JSON -> List<ProductInfo>
        } catch (RestClientException ex) {
            throw new InventoryUnavailableException("No se pudo consultar el inventario", ex);
        }
    }
}
```

| Detalle | Por qué |
|---|---|
| `queryParam("sku", skus)` con una colección | Genera `?sku=A&sku=B` y codifica caracteres especiales |
| `ParameterizedTypeReference` | Por el *borrado de tipos* de Java, `List<ProductInfo>.class` no existe. Esta clase anónima conserva el tipo genérico |
| `ProductInfo` con menos campos que el producto real | El cliente **solo declara lo que usa**; Jackson ignora el resto. Si inventario agrega campos, order-service no se rompe |
| Convertir a `InventoryUnavailableException` | El resto del código no depende de excepciones HTTP. El `ApiExceptionHandler` lo traduce a 503 |

### Otras formas

```java
// POST con cuerpo
Product p = rest.post().uri("/api/products/{sku}/restock", sku)
        .body(Map.of("quantity", 5))
        .retrieve()
        .body(Product.class);

// Respuesta completa (status + headers + body)
ResponseEntity<Order> r = rest.get().uri("/api/orders/{id}", id).retrieve().toEntity(Order.class);
```

## Paso 3 · Manejo centralizado de errores (gateway)

En el gateway, cualquier 4xx/5xx de un servicio se convierte en una excepción propia que conserva
el **detalle** del ProblemDetail remoto:

```java
private static RestClient configure(RestClient.Builder builder, String baseUrl, String service, JsonMapper json) {
    return builder.clone()
            .baseUrl(baseUrl)
            .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                throw new RemoteServiceException(service, response.getStatusCode().value(),
                        readDetail(json, response.getBody()));   // lee "detail" del ProblemDetail
            })
            .build();
}
```

Así el mensaje "Productos inexistentes: NOPE" que generó order-service llega intacto al navegador.

## Lo que falta para producción

| Problema | Solución |
|---|---|
| Un servicio que no responde deja el hilo esperando | **Timeouts** de conexión y lectura (`ClientHttpRequestFactorySettings` / `spring.http.clients.*`) |
| Un servicio caído recibe miles de peticiones que fallarán | **Circuit breaker** (Resilience4j) |
| Fallos transitorios | **Reintentos** con backoff (solo para operaciones idempotentes como GET) |

🧪 **Compruébalo**: `docker compose stop inventory-service` y crea un pedido: 503 "No se pudo
consultar el inventario". Vuelve a levantarlo con `docker compose start inventory-service`.

## Para recordar

- 💡 `RestClient` desde el `RestClient.Builder` autoconfigurado; un bean por servicio con su `baseUrl`.
- 💡 `get().uri(...).retrieve().body(Tipo)`; genéricos con `ParameterizedTypeReference`.
- 💡 Traduce errores remotos a excepciones propias en el borde.

---

⬅️ [Flyway](06-flyway.md) · ➡️ [Configuración, scheduling y Actuator](08-configuracion-scheduling-actuator.md)
