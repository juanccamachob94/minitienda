# docker-dev 5 · Agregar las aplicaciones al orquestador

Cada vez que construyas un servicio nuevo, lo "suscribes" a docker-dev en tres pasos.

## Paso 1 · El servicio necesita un Dockerfile

Lo explica [Spring Boot 10 · Dockerfile](../02-spring-boot/10-dockerfile.md) para los servicios Java
y [React 2 · Proyecto con Vite](../06-react/02-proyecto-vite.md) para el frontend.

## Paso 2 · Declararlo en `compose.yml`

### Un servicio Java con base de datos

```yaml
order-service:
  <<: *java-app                          # restart, mem_limit, environment base, depends_on base
  build:
    context: ../order-service            # carpeta hermana
  profiles: [order-service]              # solo arranca si está en APPS
  environment:
    <<: *java-env
    SERVER_PORT: 8081
    DB_URL: jdbc:oracle:thin:@oracle:1521/FREEPDB1   # "oracle" = nombre del servicio
    INVENTORY_URL: http://inventory-service:8082
  ports:
    - '8081:8081'
  depends_on:
    <<: *java-depends                    # kafka healthy + kafka-init completado
    oracle:
      condition: service_healthy
  healthcheck: &java-health
    test: ['CMD-SHELL', 'curl -sf http://localhost:$${SERVER_PORT}/actuator/health > /dev/null']
    interval: 10s
    timeout: 5s
    retries: 18
    start_period: 20s
    start_interval: 2s
```

**¿Cómo llegan estas variables a Spring?** Spring Boot lee variables de entorno y las convierte en
propiedades con *relaxed binding*: `SERVER_PORT` → `server.port`. Las otras (`DB_URL`,
`INVENTORY_URL`) las usamos explícitamente en `application.yml` con `${DB_URL:valor-por-defecto}`.

| Variable | En el IDE (por defecto en application.yml) | En Docker (compose.yml) |
|---|---|---|
| `DB_URL` | `jdbc:oracle:thin:@localhost:1521/FREEPDB1` | `...@oracle:1521/FREEPDB1` |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | `kafka:19092` |
| `INVENTORY_URL` | `http://localhost:8082` | `http://inventory-service:8082` |

### Un servicio sin base (notification-service)

No declara `oracle` en `depends_on` ni `DB_URL`. Reutiliza el healthcheck con `healthcheck: *java-health`.

### El frontend

```yaml
store-web:
  build:
    context: ../store-web
    dockerfile: Dockerfile.dev           # imagen de desarrollo (Vite), no de producción
  profiles: [store-web]
  environment:
    GATEWAY_URL: http://graphql-gateway:8080   # destino del proxy de Vite
    VITE_USE_POLLING: 'true'
  ports:
    - '5173:5173'
  volumes:
    - ../store-web:/app                          # tu código, para recarga en caliente
    - store_web_node_modules:/app/node_modules   # dependencias de Linux, aparte
```

## Paso 3 · Agregarlo a `APPS`

```dotenv
APPS=order-service,inventory-service,notification-service,graphql-gateway,store-web
```

Y en `.env.example` para los demás. Luego:

```bash
make apps                       # construye y levanta lo que falte
make restart order-service      # tras cambiar código de ese servicio
```

## El ciclo de trabajo diario

```mermaid
flowchart LR
    A[Editas código] --> B{¿Dónde corre?}
    B -->|Docker| C["make restart servicio<br/>(~30-60 s: reconstruye la imagen)"]
    B -->|IDE| D["DevTools reinicia solo<br/>(~3 s)"]
    B -->|store-web| E["Vite recarga el navegador<br/>(instantáneo)"]
    C --> F[make logs servicio]
    D --> F
```

Consejo: deja en Docker todo lo que **no** estás tocando y corre en el IDE lo que sí.

## ✅ Checklist de docker-dev

- [ ] `make infra` deja oracle, kafka y kafka-ui en `healthy` y crea 6 tópicos.
- [ ] `make sql-orders` y `make sql-inventory` conectan.
- [ ] Kafka UI muestra el clúster `minitienda` en http://localhost:8090.
- [ ] Cada app nueva tiene `profiles`, healthcheck y está en `.env.example`.

---

⬅️ [Makefile y .env](04-makefile-y-env.md) · ➡️ [Spring Boot: fundamentos](../02-spring-boot/01-fundamentos.md)
