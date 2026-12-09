# ADR-009 · Spring Boot 4 sobre Java 21

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- A diciembre de 2026, la versión estable de Spring Boot es la **4.2** (Spring Framework 7). La
  rama 3.x terminó su soporte gratuito.
- Java 21 es LTS, ampliamente adoptado; Java 25 también es LTS pero más reciente en las empresas.
- Mucho material en internet sigue escrito para Spring Boot 3: hay que conocer las diferencias.

## Decisión

Usaremos **Spring Boot 4.2.0** con **Java 21** y Maven (con Maven Wrapper).

### Lo que cambia respecto a Spring Boot 3 (y verás en este proyecto)

| Tema | Spring Boot 3 | Spring Boot 4 (este proyecto) |
|---|---|---|
| Starter web | `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| Kafka | dependencia `spring-kafka` | `spring-boot-starter-kafka` |
| Flyway | basta `flyway-core` | `spring-boot-starter-flyway` (+ `flyway-database-oracle`) |
| RestClient | incluido en web | `spring-boot-starter-restclient` |
| Pruebas web | `@WebMvcTest` en `spring-boot-test-autoconfigure` | `spring-boot-starter-webmvc-test`, paquete `org.springframework.boot.webmvc.test.autoconfigure` |
| Jackson | 2.x, `com.fasterxml.jackson.databind.ObjectMapper` | **3.x**, `tools.jackson.databind.json.JsonMapper` (excepciones no verificadas) |
| JSON en Kafka | `JsonSerializer`, `StringJsonMessageConverter` | `JacksonJsonSerializer`, `StringJacksonJsonMessageConverter` |
| Mocks en pruebas | `@MockBean` (eliminado) | `@MockitoBean` |
| Hibernate | 6.x | **7.x** (`Instant` → TIMESTAMP WITH TIME ZONE por defecto) |

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Spring Boot 3.5** | Mucho material disponible, pero sin soporte gratuito y quedaría desactualizado al terminar el curso. Las diferencias se documentan arriba para poder leer material antiguo. |
| **Java 25** | Válido. Java 21 sigue siendo el más común en empresas en 2026 y tiene todo lo que usamos (records, *switch* con patrones, hilos virtuales). |
| **Gradle** | Igual de bueno; Maven es más común en proyectos empresariales con Oracle. |

## Consecuencias

**Positivas**: APIs actuales (JdbcClient, RestClient, MockMvcTester, hilos virtuales); starters
modulares (solo se carga lo que se usa).

**Negativas**: algunos tutoriales y respuestas en internet no aplican tal cual; hay que traducir
nombres de clases (la tabla de arriba ayuda).

---

⬅️ [ADR-008](ADR-008-flyway.md) · ➡️ Siguiente parte: [TDD](../03-tdd/README.md)
