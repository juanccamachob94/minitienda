# Spring Boot 8 · Tareas programadas, hilos virtuales, Actuator y DevTools

## 1. Tareas programadas con `@Scheduled`

El relay del outbox se ejecuta solo, cada 500 ms:

```java
@SpringBootApplication
@EnableScheduling                 // activa el soporte de @Scheduled
@ConfigurationPropertiesScan
public class OrderServiceApplication { ... }
```

```java
@Component
public class OutboxPublisher {

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms}")
    public void publishPending() { ... }
}
```

| Atributo | Significado | Cuándo usarlo |
|---|---|---|
| `fixedDelay` | Espera N ms **desde que termina** una ejecución | ✅ Trabajos que pueden tardar: nunca se solapan |
| `fixedRate` | Arranca cada N ms **desde que empezó** la anterior | Mediciones periódicas |
| `cron = "0 0 3 * * *"` | Expresión cron (segundo minuto hora día mes día-semana) | "Todos los días a las 3:00" |
| `initialDelay` | Espera antes de la primera ejecución | Dar tiempo a que arranque todo |
| `...String` | Versión que acepta `${propiedad}` | Configurable por entorno |

⚠️ Por defecto **todas** las tareas comparten **un solo hilo**. Si una se bloquea, las demás
esperan. Se ajusta con `spring.task.scheduling.pool.size`.

⚠️ Con **varias instancias** del servicio, cada una ejecuta su `@Scheduled`. Para el outbox eso
significaría publicar duplicados (o en desorden). Soluciones: `SELECT ... FOR UPDATE SKIP LOCKED`
([ejercicio 4](../../05-practica/02-ejercicios.md)) o un bloqueo distribuido (ShedLock).

## 2. Hilos virtuales (Java 21)

```yaml
# graphql-gateway/application.yml
spring:
  threads:
    virtual:
      enabled: true
```

- Un hilo **de plataforma** es un hilo del sistema operativo: caro (~1 MB de pila), así que Tomcat
  usa un pool de ~200. Con 200 peticiones esperando a la red, la petición 201 espera.
- Un hilo **virtual** lo gestiona la JVM: cuesta casi nada y, cuando se bloquea esperando E/S, la
  JVM **libera** el hilo real para otro trabajo. Puedes tener cientos de miles.
- Con esa línea, Tomcat, `@Scheduled`, `@Async` y los listeners de Kafka usan hilos virtuales.

El gateway es el caso ideal: casi todo su tiempo es **esperar** respuestas HTTP de otros servicios.
Es la razón por la que `RestClient` (bloqueante) basta y no hace falta programación reactiva.

## 3. Actuator: la app se describe a sí misma

```xml
<artifactId>spring-boot-starter-actuator</artifactId>
```

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,flyway,metrics    # por defecto solo "health"
```

```bash
curl -s localhost:8081/actuator/health | jq
```

```json
{
  "status": "UP",
  "components": {
    "db": { "status": "UP", "details": { "database": "Oracle", "validationQuery": "isValid()" } },
    "diskSpace": { "status": "UP" },
    "ping": { "status": "UP" }
  }
}
```

(Para ver `components` hace falta `management.endpoint.health.show-details: always`; por defecto
solo se ve `status`, que es lo que necesita Docker.)

| Uso | Endpoint |
|---|---|
| Healthcheck de Docker / Kubernetes | `/actuator/health` (también `/health/liveness` y `/health/readiness`) |
| Qué migraciones se aplicaron | `/actuator/flyway` |
| Métricas (Micrometer) | `/actuator/metrics/http.server.requests`, `.../hikaricp.connections.active`, `.../kafka.consumer.fetch.manager.records.lag` |
| Prometheus | Agrega `micrometer-registry-prometheus` y expón `prometheus` |

⚠️ En producción **no** expongas todo (`include: "*"`): `env`, `heapdump` o `beans` revelan
secretos e internals. Expón lo mínimo y protégelo.

## 4. DevTools: reinicio automático en el IDE

```xml
<artifactId>spring-boot-devtools</artifactId>
<scope>runtime</scope>
<optional>true</optional>
```

- Cuando recompilas una clase, reinicia la app en ~2-3 s (más rápido que un arranque completo
  porque reutiliza el *classloader* de las dependencias).
- Se **desactiva solo** cuando la app corre desde un jar empaquetado (`java -jar`), así que en
  Docker no hace nada.
- En IntelliJ: activa *Build project automatically* o recompila con Ctrl/⌘+F9.

## 5. Logging

```yaml
logging:
  level:
    com.minitienda: DEBUG                    # tu código
    org.springframework.jdbc.core: DEBUG     # SQL de JdbcClient
    org.hibernate.SQL: DEBUG                 # SQL de Hibernate
    org.apache.kafka: WARN                   # Kafka es muy hablador en INFO
```

En el código, SLF4J con parámetros `{}` (no concatenes: el mensaje solo se construye si el nivel
está activo):

```java
private static final Logger log = LoggerFactory.getLogger(OrderService.class);
log.info("Pedido {} creado para {} ({} líneas)", id, email, lines.size());
```

## Para recordar

- 💡 `@EnableScheduling` + `@Scheduled(fixedDelay…)`; cuidado con varias instancias.
- 💡 `spring.threads.virtual.enabled: true`: código bloqueante simple que escala.
- 💡 Actuator `/health` es el contrato con el orquestador.
- 💡 DevTools solo en desarrollo; se apaga solo en el jar.

---

⬅️ [RestClient](07-restclient.md) · ➡️ [Pruebas](09-pruebas.md)
