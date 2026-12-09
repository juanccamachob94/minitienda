# Spring Boot 1 · Fundamentos: qué problema resuelve y cómo funciona por dentro

## Spring vs Spring Boot

| | Qué es |
|---|---|
| **Spring Framework** | Un contenedor que **crea y conecta los objetos** de tu aplicación (inversión de control), más módulos: web (MVC), datos (JDBC, transacciones), mensajería… |
| **Spring Boot** | Una capa encima que **configura Spring sola** según lo que haya en el classpath, trae un servidor web embebido y empaqueta todo en un `.jar` ejecutable |

Antes de Spring Boot, montar una app con base de datos y web era escribir decenas de beans de
configuración y desplegar un `.war` en un Tomcat externo. Con Spring Boot: agregas una dependencia
y escribes tu código.

## Concepto 1 · Inversión de control (IoC) e inyección de dependencias (DI)

Sin Spring, cada clase crea lo que necesita:

```java
public class OrderService {
    private final OrderRepository repo = new OrderRepository(new HikariDataSource(...));  // 😬
}
```

Problemas: `OrderService` sabe cómo construir una conexión a la base; no puedes sustituir el
repositorio en una prueba; si diez clases lo necesitan, hay diez conexiones.

Con Spring, la clase **declara** lo que necesita y **otro** (el contenedor) se lo da:

```java
@Service
public class OrderService {
    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {   // Spring llama a este constructor
        this.orders = orders;
    }
}
```

Eso es **inyección de dependencias por constructor**. El control de "quién crea qué" se
**invierte**: ya no lo tiene tu clase, lo tiene Spring.

💡 Usa siempre inyección **por constructor** (no `@Autowired` en campos): los campos pueden ser
`final`, la clase no compila sin sus dependencias y en las pruebas haces `new OrderService(mock)`.
Con un solo constructor no hace falta `@Autowired`.

## Concepto 2 · Beans y el ApplicationContext

- Un **bean** es un objeto que Spring crea, configura y guarda.
- El **ApplicationContext** es el contenedor que los guarda. Al arrancar, los crea en el orden
  correcto (primero las dependencias) y los conecta.
- Por defecto cada bean es **singleton**: una sola instancia compartida por toda la app. Por eso
  los beans **no deben guardar estado de una petición** en campos (varios hilos los usan a la vez).

### Dos maneras de declarar beans

**1. Anotar la clase** (para tus clases):

| Anotación | Uso convencional |
|---|---|
| `@Component` | Genérica |
| `@Service` | Lógica de negocio |
| `@Repository` | Acceso a datos (además traduce excepciones SQL a `DataAccessException`) |
| `@Controller` / `@RestController` | Entrada web |
| `@Configuration` | Clase que declara beans con `@Bean` |

**2. Métodos `@Bean`** en una clase `@Configuration` (para objetos de librerías que no puedes anotar):

```java
@Configuration
public class HttpClientsConfig {
    @Bean
    RestClient inventoryRestClient(RestClient.Builder builder, AppProperties props) {
        return builder.baseUrl(props.inventoryUrl()).build();
    }
}
```

Los parámetros del método también se inyectan. El nombre del bean es el nombre del método
(`inventoryRestClient`), y así se resuelve cuál inyectar cuando hay varios del mismo tipo: en el
gateway hay tres `RestClient` y cada cliente pide el suyo por nombre de parámetro.

## Concepto 3 · Autoconfiguración

`@SpringBootApplication` incluye `@EnableAutoConfiguration`. Al arrancar, Spring Boot revisa cientos
de **clases de autoconfiguración** condicionales:

```text
¿Está ojdbc en el classpath y hay spring.datasource.url?   → crea un DataSource (HikariCP)
¿Hay un DataSource y Flyway en el classpath?               → ejecuta las migraciones
¿Está spring-kafka?                                        → crea KafkaTemplate y la fábrica de listeners
¿Hay un bean RecordMessageConverter definido por mí?       → lo conecta a esa fábrica
¿Ya definí yo un bean de ese tipo?                         → respeta el mío (@ConditionalOnMissingBean)
```

Por eso en este proyecto no hay ninguna clase que cree un `DataSource`, un `KafkaTemplate` o un
`JdbcClient`: Spring Boot los crea porque detecta las librerías.

🧪 **Compruébalo**: arranca un servicio con `--debug` y verás el *Conditions Evaluation Report*:
qué autoconfiguraciones se aplicaron (*Positive matches*) y por qué otras no.

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--debug
```

## Concepto 4 · Starters

Un **starter** es una dependencia que trae un conjunto coherente de librerías. En Spring Boot 4:

| Starter | Trae |
|---|---|
| `spring-boot-starter-webmvc` | Spring MVC, Tomcat embebido, Jackson |
| `spring-boot-starter-jdbc` | JDBC, HikariCP, JdbcClient, transacciones |
| `spring-boot-starter-data-jpa` | Hibernate, Spring Data JPA (+ todo lo de jdbc) |
| `spring-boot-starter-flyway` | Flyway y su autoconfiguración |
| `spring-boot-starter-kafka` | Spring Kafka y su autoconfiguración |
| `spring-boot-starter-validation` | Hibernate Validator (Bean Validation) |
| `spring-boot-starter-actuator` | `/actuator/health`, métricas |
| `spring-boot-starter-graphql` | Spring for GraphQL |
| `spring-boot-starter-restclient` | `RestClient.Builder` autoconfigurado |

Las **versiones** no se escriben: las fija el `spring-boot-starter-parent`, que garantiza que todas
sean compatibles entre sí.

## Concepto 5 · El ciclo de vida al arrancar

```mermaid
flowchart TB
    A["main() → SpringApplication.run()"] --> B["Lee configuración<br/>(application.yml, variables de entorno)"]
    B --> C["Escanea @Component en el paquete y subpaquetes"]
    C --> D["Evalúa autoconfiguraciones"]
    D --> E["Crea los beans en orden de dependencias"]
    E --> F["Flyway migra la base"]
    F --> G["Hibernate valida entidades vs tablas"]
    G --> H["Arranca Tomcat (puerto 8081)"]
    H --> I["Arranca listeners de Kafka y @Scheduled"]
    I --> J["Started OrderServiceApplication in 13.7 seconds"]
```

⚠️ El escaneo empieza en el paquete de la clase `@SpringBootApplication`
(`com.minitienda.orders`). Una clase en `com.otra.cosa` **no se detecta**.

## Concepto 6 · Proxies: cómo funcionan `@Transactional` y compañía

Cuando anotas un método con `@Transactional`, Spring no modifica tu clase: crea un **proxy** (un
objeto que la envuelve) y es el proxy lo que inyecta a los demás.

```mermaid
sequenceDiagram
    participant C as OrderService
    participant P as Proxy de OrderProcedures
    participant T as OrderProcedures (real)
    C->>P: createOrder(...)
    P->>P: BEGIN transacción
    P->>T: createOrder(...)
    T-->>P: id
    P->>P: COMMIT (o ROLLBACK si hubo excepción)
    P-->>C: id
```

⚠️ **Trampa clásica (auto-invocación)**: si un método de una clase llama a **otro método
`@Transactional` de la misma clase** (`this.otro()`), la llamada no pasa por el proxy y la anotación
**se ignora**. Por eso en order-service la transacción está en `OrderProcedures.createOrder`, que
es otro bean distinto de `OrderService`, quien lo llama.

Lo mismo aplica a `@Async`, `@Cacheable` y similares.

## Para recordar

- 💡 Spring = contenedor de beans + DI. Spring Boot = autoconfiguración + servidor embebido + starters.
- 💡 Inyección por constructor, campos `final`.
- 💡 Los beans son singletons: sin estado mutable de la petición en campos.
- 💡 Anotaciones como `@Transactional` funcionan por **proxy**: no sirven en llamadas internas ni en métodos privados.

---

⬅️ [docker-dev](../01-docker-dev/05-agregar-las-apps.md) · ➡️ [Crear el proyecto](02-crear-el-proyecto.md)
