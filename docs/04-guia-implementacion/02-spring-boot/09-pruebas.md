# Spring Boot 9 · Pruebas

> La estrategia general está en [TDD 8](../../03-tdd/08-pruebas-y-observabilidad.md). Aquí, cómo se escribe cada tipo.

`spring-boot-starter-test` (incluido en `spring-boot-starter-webmvc-test`) trae: **JUnit 5**,
**AssertJ** (aserciones fluidas), **Mockito** (dobles de prueba), **JSONPath** y el soporte de
pruebas de Spring.

## Tipo 1 · Prueba unitaria pura (sin Spring)

`OrderServiceTest`: ¿el servicio usa el precio del catálogo y no uno del cliente?

```java
@ExtendWith(MockitoExtension.class)       // Mockito sin Spring: arranca en milisegundos
class OrderServiceTest {

    @Mock InventoryClient inventory;      // dobles: devuelven lo que les digamos
    @Mock OrderProcedures procedures;
    @Mock OrderRepository orders;

    OrderService service;

    @BeforeEach
    void setUp() {
        // como la inyección es por constructor, crear el objeto es trivial
        service = new OrderService(inventory, procedures, orders, JsonMapper.builder().build());
    }

    @Test
    void rechazaElPedidoSiAlgunSkuNoExisteEnElCatalogo() {
        // given: el catálogo solo conoce KB-001
        given(inventory.findBySkus(any())).willReturn(List.of(
                new ProductInfo("KB-001", "Teclado", new BigDecimal("1299.00"), 10)));

        var request = new CreateOrderRequest("ana@test.com", List.of(
                new CreateOrderRequest.Line("KB-001", 1),
                new CreateOrderRequest.Line("NOPE", 1)));

        // when + then
        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(InvalidOrderException.class)
                .hasMessageContaining("NOPE");
        verify(procedures, never()).createOrder(anyString(), anyString());   // ¡ni se intentó!
    }
}
```

| Herramienta | Para qué |
|---|---|
| `given(...).willReturn(...)` | Programar la respuesta del doble (estilo BDD) |
| `verify(mock).metodo(...)` / `never()` / `times(n)` | Comprobar **cómo** se usó |
| `ArgumentCaptor` | Capturar el argumento real para inspeccionarlo (el JSON enviado a PL/SQL) |
| `assertThat(x).isEqualTo(y)` | AssertJ: legible y con buenos mensajes de error |
| `assertThatThrownBy(() -> ...)` | Verificar excepciones |

Patrón **Given / When / Then** (o *Arrange / Act / Assert*): prepara, ejecuta, comprueba.

## Tipo 2 · Rebanada web con `@WebMvcTest`

Levanta **solo la capa web**: controladores, Jackson, validación, `@RestControllerAdvice`. Nada de
base de datos, Kafka ni servicios: lo que el controlador necesita se reemplaza con `@MockitoBean`.

```java
@WebMvcTest(ProductController.class)
class ProductControllerTest {

    @Autowired MockMvcTester mvc;                  // cliente HTTP simulado (sin red)
    @MockitoBean ProductRepository products;       // reemplaza el bean real por un mock

    @Test
    void responde404SiElProductoNoExiste() {
        given(products.findBySku("NOPE")).willReturn(Optional.empty());

        assertThat(mvc.get().uri("/api/products/NOPE"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("El producto NOPE no existe");
    }

    @Test
    void rechazaCantidadesNegativasAlReabastecer() {
        assertThat(mvc.post().uri("/api/products/KB-001/restock")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\": -5}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }
}
```

Qué prueba realmente: la **ruta**, la **deserialización**, la **validación** y la **traducción de
errores** a HTTP, cosas que una prueba unitaria del controlador no vería.

Novedades de Spring Boot 4 / Spring 7:

| Antes | Ahora |
|---|---|
| `@MockBean` (Spring Boot) | `@MockitoBean` (Spring Framework) |
| `MockMvc` + `andExpect(jsonPath(...))` | `MockMvcTester` con AssertJ |
| `org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest` | `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` (módulo `spring-boot-starter-webmvc-test`) |

## Tipo 3 · Rebanada GraphQL con `@GraphQlTest`

```java
@GraphQlTest(OrderGraphQlController.class)
class OrderGraphQlControllerTest {

    @Autowired GraphQlTester graphQl;
    @MockitoBean OrderClient orders;
    @MockitoBean InventoryClient inventory;

    @Test
    void resuelveLosProductosDeTodasLasLineasConUnaSolaLlamada() {
        // 2 pedidos con 3 líneas en total ...
        graphQl.document("""
                query { orders(customerEmail: "ana@test.com") { id items { sku product { name } } } }
                """)
                .execute()
                .path("orders[0].items[1].product.name").entity(String.class).isEqualTo("Mouse");

        verify(inventory, times(1)).findBySkus(anyCollection());   // ← la prueba de @BatchMapping
    }
}
```

Esta prueba protege una **propiedad de rendimiento**: si alguien cambia `@BatchMapping` por
`@SchemaMapping`, el resultado seguiría siendo correcto pero haría 3 llamadas, y la prueba falla.

## Tipo 4 · Prueba de lógica de un listener sin Kafka

`OrderNotificationListenerTest` llama a los métodos del listener **directamente** con objetos
evento. Un `@KafkaListener` es un método normal: la anotación solo lo conecta a Kafka.

## Ejecutar

```bash
./mvnw test                                    # en un servicio
./mvnw test -Dtest=OrderServiceTest            # una clase
cd docker-dev && make test                     # los 4 servicios, en Docker
```

## Más allá: pruebas de integración con Testcontainers

Para probar repositorios y listeners contra **Oracle y Kafka reales**:

```java
@SpringBootTest
@Testcontainers
class OrderFlowIT {
    @Container @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Container @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");
    ...
}
```

`@ServiceConnection` configura `spring.datasource.*` y `spring.kafka.*` automáticamente. No se
incluyó en el proyecto por el costo en memoria y tiempo, pero es el siguiente paso natural
([ejercicio 8](../../05-practica/02-ejercicios.md)).

## Para recordar

- 💡 Unitaria (Mockito, sin Spring) para lógica; `@WebMvcTest` para HTTP; `@GraphQlTest` para GraphQL.
- 💡 `@MockitoBean` reemplaza un bean dentro de una rebanada.
- 💡 `MockMvcTester` + AssertJ es el estilo moderno.
- 💡 Inyección por constructor = pruebas unitarias triviales.

---

⬅️ [Configuración y Actuator](08-configuracion-scheduling-actuator.md) · ➡️ [Dockerfile](10-dockerfile.md)
