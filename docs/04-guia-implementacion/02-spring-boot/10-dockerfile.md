# Spring Boot 10 · Empaquetar en Docker

## El Dockerfile (igual en los cuatro servicios, salvo el puerto)

```dockerfile
# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests \
    && cp target/*.jar app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/app.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
```

## Por qué cada parte

### Construcción en dos etapas (*multi-stage*)

| Etapa | Contiene | Tamaño aprox. |
|---|---|---|
| `build` | JDK + Maven + código fuente + dependencias | ~800 MB |
| Final | Solo JRE + el jar | ~300 MB |

La imagen final no lleva compilador, Maven ni código fuente: es más pequeña, se descarga antes y
tiene **menos superficie de ataque**.

### Orden de capas para aprovechar la caché

Docker reutiliza una capa si ni ella ni las anteriores cambiaron.

1. `COPY pom.xml` + `dependency:go-offline` → descarga dependencias. Esta capa **solo se repite si
   cambia el `pom.xml`**.
2. `COPY src` + `package` → compila. Se repite con cada cambio de código, pero las dependencias ya
   están.

Si copiaras todo de una vez, cada cambio de una línea volvería a descargar cientos de MB.

### `--mount=type=cache,target=/root/.m2`

Una caché de BuildKit que persiste **entre construcciones** (y entre servicios). Aunque cambie el
pom, solo se descargan las dependencias nuevas.

### `-DskipTests`

Las pruebas se ejecutan aparte (`make test` o en CI). Construir la imagen debe ser rápido.

### `java -jar app.jar`

El *fat jar* de Spring Boot trae todo dentro. La configuración de memoria llega por
`JAVA_TOOL_OPTIONS` desde compose ([docker-dev 1](../01-docker-dev/01-conceptos-docker-compose.md)).

### `curl` para el healthcheck

La imagen `eclipse-temurin` (basada en Ubuntu) ya trae `curl`, que usa el healthcheck de compose.

## Alternativas que conviene conocer

| Opción | Ventaja |
|---|---|
| `./mvnw spring-boot:build-image` | Imagen con *Cloud Native Buildpacks*, sin Dockerfile |
| Capas del jar (`java -Djarmode=tools -jar app.jar extract --layers`) | Separa dependencias y código en capas distintas de la imagen final |
| CDS / AOT cache (Java 21+/24+) | Arranque más rápido |
| GraalVM native image | Arranque en milisegundos y poca memoria, a cambio de compilación lenta y restricciones |
| Ejecutar como usuario no root (`USER`) | Buena práctica de seguridad en producción |

## `.dockerignore`

```text
target/
.idea/
*.iml
```

Evita enviar a Docker archivos que no se usan (y que invalidarían la caché).

## 🧪 Compruébalo

```bash
cd docker-dev
make restart inventory-service      # reconstruye y recrea; observa qué pasos dicen CACHED
docker image ls | grep minitienda
```

## ✅ Checklist de Spring Boot

- [ ] Entiendes por qué la inyección es por constructor y qué es un proxy.
- [ ] Sabes qué autoconfiguración crea `DataSource`, `JdbcClient`, `KafkaTemplate`.
- [ ] Puedes escribir un endpoint con validación y errores ProblemDetail.
- [ ] Sabes llamar a un procedimiento y a una función PL/SQL desde Java.
- [ ] Sabes por qué la transacción no debe envolver una llamada HTTP.
- [ ] Sabes detectar y resolver un N + 1 con JPA.
- [ ] Sabes escribir una prueba unitaria y una `@WebMvcTest`.

---

⬅️ [Pruebas](09-pruebas.md) · ➡️ [PL/SQL: Oracle para desarrolladores](../03-plsql-oracle/01-oracle-para-desarrolladores.md)
