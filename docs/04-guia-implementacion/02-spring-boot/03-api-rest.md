# Spring Boot 3 · API REST: controladores, DTOs, validación y errores

## Cómo procesa Spring MVC una petición

```mermaid
flowchart LR
    R["HTTP POST /api/orders<br/>JSON"] --> DS[DispatcherServlet]
    DS --> HM["Busca el método<br/>(@PostMapping)"]
    HM --> AR["Convierte el JSON a objeto (Jackson)<br/>y valida (@Valid)"]
    AR --> C["Tu método del controller"]
    C --> RV["Convierte el retorno a JSON"]
    RV --> RESP[HTTP 201 + JSON]
    C -. excepción .-> EH["@RestControllerAdvice<br/>→ ProblemDetail"]
    AR -. validación falla .-> EH
```

## Paso 1 · Un DTO como record

```java
public record Product(String sku, String name, String description, String category,
                      BigDecimal price, int available, int reserved) { }
```

- **Record**: inmutable, con constructor, *getters* (`sku()`), `equals`, `hashCode` y `toString`.
  Perfecto para datos que solo viajan.
- **`BigDecimal` para dinero**: `double` no puede representar exactamente 0.1. En Java,
  `0.1 + 0.2 == 0.30000000000000004`.
- Jackson serializa records sin configuración: `{"sku":"KB-001","price":1299,...}`.

## Paso 2 · El controlador

```java
@RestController                       // @Controller + @ResponseBody: devuelve datos, no vistas
@RequestMapping("/api/products")      // prefijo común
public class ProductController {

    private final ProductRepository products;

    public ProductController(ProductRepository products) {
        this.products = products;
    }

    @GetMapping                                        // GET /api/products?sku=A&sku=B
    public List<Product> list(@RequestParam(name = "sku", required = false) List<String> skus) {
        return (skus == null || skus.isEmpty()) ? products.findAll() : products.findBySkus(skus);
    }

    @GetMapping("/{sku}")                              // GET /api/products/KB-001
    public Product get(@PathVariable String sku) {
        return products.findBySku(sku).orElseThrow(() -> new ProductNotFoundException(sku));
    }

    @PostMapping("/{sku}/restock")
    @Transactional
    public Product restock(@PathVariable String sku, @Valid @RequestBody RestockRequest request) {
        products.restock(sku, request.quantity());
        return get(sku);
    }
}
```

| Anotación | Lee de |
|---|---|
| `@PathVariable` | La ruta: `/{sku}` |
| `@RequestParam` | La query string: `?sku=A&sku=B` (repetido → lista) |
| `@RequestBody` | El cuerpo JSON |
| `@RequestHeader` | Una cabecera |

### Devolver un código distinto de 200: `ResponseEntity`

```java
@PostMapping
public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
    OrderResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/orders/" + created.id())).body(created);
}
```

`201 Created` + cabecera `Location` es la forma REST de decir "lo creé y está aquí".

### Controladores delgados

El controlador **solo** traduce HTTP ↔ Java: valida, llama al servicio y arma la respuesta. La
lógica va en el servicio. Así la lógica se prueba sin HTTP y el controlador es trivial.

## Paso 3 · Validación con Bean Validation

```java
public record CreateOrderRequest(
        @NotBlank @Email String customerEmail,
        @NotEmpty @Size(max = 20) List<@Valid Line> items) {

    public record Line(
            @NotBlank String sku,
            @Positive @Max(100) int quantity) { }
}
```

- `@Valid` en el parámetro del controlador activa la validación antes de llamar al método.
- `List<@Valid Line>`: valida también **cada elemento** (sin esto, solo se valida la lista).
- Si algo falla: `MethodArgumentNotValidException` → 400.

| Anotación | Regla |
|---|---|
| `@NotNull` | No null |
| `@NotBlank` | String no null y con algún carácter que no sea espacio |
| `@NotEmpty` | Colección o String no vacío |
| `@Email` | Formato de correo |
| `@Positive`, `@Min`, `@Max` | Rangos numéricos |
| `@Size(min, max)` | Longitud de String o tamaño de colección |
| `@Pattern(regexp=...)` | Expresión regular |

## Paso 4 · Errores con `@RestControllerAdvice` y ProblemDetail

```java
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidOrderException.class)
    ProblemDetail invalidOrder(InvalidOrderException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail notFound(OrderNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    // Personaliza el 400 de @Valid para decir QUÉ campo falló
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return handleExceptionInternal(ex, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }
}
```

- `@RestControllerAdvice` aplica a **todos** los controladores.
- `ProblemDetail` es el formato estándar RFC 9457: `{"type","title","status","detail","instance"}`.
- Extender `ResponseEntityExceptionHandler` maneja por ti todos los errores de Spring MVC (método
  no permitido, JSON ilegible, tipo incorrecto) con el mismo formato.
- `spring.web.locale: es` + `locale-resolver: fixed` → los mensajes salen en español
  (`"debe ser mayor que 0"`) aunque el cliente no envíe `Accept-Language`.

Resultado real:

```bash
curl -s -X POST localhost:8081/api/orders -H 'content-type: application/json' \
     -d '{"customerEmail":"x","items":[{"sku":"KB-001","quantity":0}]}'
```
```json
{"detail":"customerEmail: debe ser una dirección de correo electrónico con formato correcto; items[0].quantity: debe ser mayor que 0","status":400,"title":"Bad Request"}
```

### Excepciones de dominio

```java
public class OrderNotFoundException extends RuntimeException {
    public static OrderNotFoundException of(long id) {
        return new OrderNotFoundException("El pedido " + id + " no existe");
    }
}
```

`RuntimeException` (no verificada): no obliga a declarar `throws` en cada capa. La capa web decide
el código HTTP; el dominio no sabe nada de HTTP.

## 🧪 Compruébalo

```bash
curl -s localhost:8082/api/products/KB-001
curl -s localhost:8082/api/products/NOPE                          # 404 ProblemDetail
curl -s 'localhost:8082/api/products?sku=KB-001&sku=MS-001'
curl -s -X POST localhost:8082/api/products/KB-001/restock -H 'content-type: application/json' -d '{"quantity":-1}'
curl -s -X POST localhost:8082/api/products/KB-001/restock -H 'content-type: application/json' -d '{"quantity":"x"}'  # JSON ilegible → 400
```

Rómpelo: quita `@Valid` del controlador y repite el `-1`. ¿Qué pasa ahora? (Respuesta: lo atrapa
PL/SQL con `ORA-20101` → 400 igualmente. Defensa en profundidad.)

## Para recordar

- 💡 Controlador delgado: HTTP ↔ Java, nada más.
- 💡 DTOs como records; `BigDecimal` para dinero.
- 💡 `@Valid` + anotaciones; `List<@Valid T>` para validar elementos.
- 💡 Un `@RestControllerAdvice` central traduce excepciones de dominio a `ProblemDetail`.

---

⬅️ [Crear el proyecto](02-crear-el-proyecto.md) · ➡️ [Acceso a datos](04-acceso-a-datos.md)
