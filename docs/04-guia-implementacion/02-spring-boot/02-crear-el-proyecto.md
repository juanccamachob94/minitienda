# Spring Boot 2 · Crear el proyecto (inventory-service)

## Paso 1 · Generar el esqueleto

Opción A, [start.spring.io](https://start.spring.io): Maven, Java 21, Spring Boot 4.2, grupo
`com.minitienda`, artefacto `inventory-service`, dependencias: *Spring Web MVC, Validation, JDBC,
Flyway, Oracle Driver, Spring for Apache Kafka, Actuator, DevTools*.

Opción B, a mano: crea esta estructura.

```text
inventory-service/
├── pom.xml
├── mvnw, .mvn/wrapper/maven-wrapper.properties   ← Maven Wrapper
├── Dockerfile
└── src/
    ├── main/
    │   ├── java/com/minitienda/inventory/InventoryServiceApplication.java
    │   └── resources/
    │       ├── application.yml
    │       └── db/migration/V1__crear_tablas.sql …
    └── test/java/com/minitienda/inventory/…
```

Generar el Maven Wrapper sin tener Maven instalado (usando Docker):

```bash
cd inventory-service
docker run --rm -v "$PWD":/app -w /app maven:3.9-eclipse-temurin-21 mvn -q wrapper:wrapper -Dtype=only-script
./mvnw -v     # descarga Maven la primera vez
```

## Paso 2 · El `pom.xml`

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.2.0</version>
</parent>

<properties>
    <java.version>21</java.version>
</properties>

<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-webmvc</artifactId>
    </dependency>
    <!-- validation, jdbc, flyway, kafka, actuator… (ver el archivo completo) -->
    <dependency>
        <groupId>org.flywaydb</groupId>
        <artifactId>flyway-database-oracle</artifactId>   <!-- soporte de Oracle para Flyway -->
    </dependency>
    <dependency>
        <groupId>com.oracle.database.jdbc</groupId>
        <artifactId>ojdbc17</artifactId>
        <scope>runtime</scope>     <!-- no se usa al compilar, solo al ejecutar -->
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-devtools</artifactId>
        <scope>runtime</scope>
        <optional>true</optional>  <!-- no se propaga ni va al jar de producción -->
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-webmvc-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-maven-plugin</artifactId>
        </plugin>
    </plugins>
</build>
```

| Elemento | Por qué |
|---|---|
| `parent` | Hereda versiones compatibles de todo (BOM), configuración de plugins y codificación UTF-8 |
| `java.version` | El parent lo usa para configurar el compilador |
| `scope runtime` | El código no importa clases de Oracle; solo usa JDBC estándar. El driver se necesita al ejecutar |
| `ojdbc17` | Driver Oracle para Java 17+ |
| `spring-boot-maven-plugin` | Empaqueta el *fat jar* (tu código + dependencias + Tomcat) y añade `mvn spring-boot:run` |

Archivo completo: [`inventory-service/pom.xml`](../../../inventory-service/pom.xml).

## Paso 3 · La clase principal

```java
package com.minitienda.inventory;

@SpringBootApplication
@ConfigurationPropertiesScan
public class InventoryServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
```

- Vive en el paquete raíz: el escaneo de componentes empieza aquí.
- `@ConfigurationPropertiesScan` registra los records `@ConfigurationProperties` (paso 5).

## Paso 4 · `application.yml`

```yaml
server:
  port: 8082

spring:
  web:
    locale: es                 # mensajes de validación en español
    locale-resolver: fixed
  application:
    name: inventory-service    # aparece en los logs: [inventory-service]
  datasource:
    url: ${DB_URL:jdbc:oracle:thin:@localhost:1521/FREEPDB1}
    username: ${DB_USER:inventory}
    password: ${DB_PASSWORD:inventory_pwd}
    hikari:
      maximum-pool-size: 5
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    producer:
      acks: all
    consumer:
      group-id: inventory-service
      auto-offset-reset: earliest
    listener:
      ack-mode: record

app:
  topics:
    orders-created: shop.orders.created
    inventory-results: shop.inventory.results

management:
  endpoints:
    web:
      exposure:
        include: health,info,flyway,metrics

logging:
  level:
    com.minitienda: DEBUG
```

### Cómo resuelve Spring un valor (precedencia, de mayor a menor)

1. Argumentos de línea de comandos (`--server.port=9000`)
2. Variables de entorno (`SERVER_PORT=9000`)
3. `application-{perfil}.yml` del perfil activo
4. `application.yml`
5. Valores por defecto de cada autoconfiguración

Y `${DB_URL:valor}` dentro del YAML significa "la variable `DB_URL` o, si no existe, `valor`".
Así **el mismo archivo** sirve en el IDE (por defecto, localhost) y en Docker (variables de compose).

💡 *Relaxed binding*: `server.port`, `SERVER_PORT` y `server-port` son la misma propiedad. Regla
para variables de entorno: mayúsculas, `.` y `-` → `_`.

### ¿Perfiles?

Spring permite `application-docker.yml` activado con `SPRING_PROFILES_ACTIVE=docker`. Aquí no hizo
falta: con variables de entorno y valores por defecto basta, y hay menos archivos que mantener.
Los perfiles son útiles cuando cambian **muchas** propiedades entre entornos.

## Paso 5 · Propiedades tipadas con `@ConfigurationProperties`

```java
@ConfigurationProperties("app.topics")
public record TopicsProperties(String ordersCreated, String inventoryResults) { }
```

Y se inyecta como cualquier bean:

```java
public InventoryEventPublisher(KafkaTemplate<String, String> kafka, JsonMapper json, TopicsProperties topics)
```

| `@Value("${app.topics.orders-created}")` | `@ConfigurationProperties` |
|---|---|
| Un valor suelto, como texto | Un grupo tipado e inmutable |
| Errores de tipeo descubiertos tarde | Validable con `@Validated` |
| Bien para uno o dos valores | Bien para configuración estructurada |

En order-service hay un ejemplo con records anidados: `AppProperties(String inventoryUrl, Topics topics, Outbox outbox)`.

## Paso 6 · Arrancar

```bash
cd docker-dev && make infra && cd ../inventory-service
./mvnw spring-boot:run
```

Busca en el log:

```text
Successfully applied 4 migrations to schema "INVENTORY", now at version v4
Tomcat started on port 8082 (http)
Started InventoryServiceApplication in 18.5 seconds
inventory-service: partitions assigned: [shop.orders.created-0, shop.orders.created-1, shop.orders.created-2]
```

🧪 `curl localhost:8082/actuator/health` → `{"status":"UP"...}`

## Para recordar

- 💡 El `parent` fija versiones; tú solo eliges starters.
- 💡 Un solo `application.yml` con `${VAR:defecto}` sirve para IDE y Docker.
- 💡 Configuración estructurada → `@ConfigurationProperties` con records.

---

⬅️ [Fundamentos](01-fundamentos.md) · ➡️ [API REST](03-api-rest.md)
