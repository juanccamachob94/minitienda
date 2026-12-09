# docker-dev 1 · Conceptos de Docker Compose que usamos

> Ya conoces Docker. Este capítulo repasa solo las piezas de Compose que usa docker-dev y por qué.

## El archivo `compose.yml` en una mirada

```yaml
name: minitienda          # nombre del proyecto: prefijo de contenedores, red y volúmenes

x-java-app: &java-app     # bloque reutilizable (ancla YAML)
  ...

services:                 # cada contenedor
  oracle: ...
  kafka: ...
  order-service: ...

volumes:                  # discos persistentes con nombre
  oracle_data:
```

## 1. `name`: un proyecto, una red

Todos los servicios del archivo quedan en la red `minitienda_default` y se ven **por su nombre**:
desde `order-service`, la base está en `oracle:1521` y Kafka en `kafka:19092`. Docker trae un DNS
interno que resuelve esos nombres. Por eso nunca escribimos IPs.

Los contenedores se llaman `minitienda-<servicio>-1` (el `1` es el número de réplica).

## 2. Anclas YAML (`&` y `*`) y claves `x-`

Los cuatro servicios Java comparten configuración. En vez de copiarla cuatro veces:

```yaml
x-java-app: &java-app          # "&java-app" define un ancla con este bloque
  restart: unless-stopped
  mem_limit: 640m
  environment: &java-env       # anclas anidadas también valen
    JAVA_TOOL_OPTIONS: -XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k
    KAFKA_BOOTSTRAP_SERVERS: kafka:19092

services:
  inventory-service:
    <<: *java-app              # "<<: *ancla" fusiona el bloque aquí
    environment:
      <<: *java-env            # hay que volver a fusionar: la fusión NO es profunda
      SERVER_PORT: 8082
```

- Compose ignora cualquier clave de primer nivel que empiece por `x-` (extensiones). Es el lugar
  convencional para las anclas.
- ⚠️ `<<:` es una fusión **superficial**: si el servicio define `environment`, reemplaza todo el
  `environment` del ancla. Por eso se vuelve a fusionar `*java-env` dentro.

## 3. `depends_on` con condiciones

```yaml
depends_on:
  oracle:
    condition: service_healthy                 # espera a que su healthcheck diga "healthy"
  kafka-init:
    condition: service_completed_successfully  # espera a que TERMINE con código 0
```

Sin condición, `depends_on` solo espera a que el contenedor **arranque**, no a que esté **listo**.
Oracle arranca en un segundo pero tarda más en aceptar conexiones: la app fallaría.

## 4. `healthcheck`

```yaml
healthcheck:
  test: ['CMD-SHELL', 'curl -sf http://localhost:$${SERVER_PORT}/actuator/health > /dev/null']
  interval: 10s       # cada cuánto se ejecuta
  timeout: 5s         # cuánto puede tardar
  retries: 18         # fallos seguidos antes de marcar "unhealthy"
  start_period: 20s   # periodo de gracia al arrancar (los fallos no cuentan)
  start_interval: 2s  # durante el start_period se revisa más seguido
```

- `CMD` ejecuta un binario directamente; `CMD-SHELL` pasa por `sh -c` (permite `>`, `|`, variables).
- `$${SERVER_PORT}`: el `$$` escapa el `$` para que **Compose** no lo reemplace al leer el archivo;
  lo reemplaza el **shell dentro del contenedor**, donde `SERVER_PORT` sí existe.

## 5. `profiles`: servicios opcionales

```yaml
order-service:
  profiles: [order-service]
```

Un servicio con `profiles` **no arranca** a menos que su perfil esté activo. El Makefile activa
los perfiles con la variable `COMPOSE_PROFILES`, que construye a partir de `APPS` del `.env`.
Los servicios sin `profiles` (oracle, kafka…) siempre están disponibles.

## 6. `build` vs `image`

```yaml
oracle:
  image: gvenzl/oracle-free:23-slim-faststart   # imagen ya hecha, se descarga

order-service:
  build:
    context: ../order-service                   # se construye desde la carpeta hermana
```

`context` es la carpeta que se envía a Docker para construir; ahí busca el `Dockerfile`.
`docker compose up --build` reconstruye si cambió algo (Docker reutiliza capas en caché).

## 7. Volúmenes: con nombre y montajes

```yaml
volumes:
  - oracle_data:/opt/oracle/oradata                          # volumen con nombre: persiste
  - ./oracle/initdb:/container-entrypoint-initdb.d:ro        # carpeta de tu Mac, solo lectura
```

| Tipo | Para qué | Se borra con |
|---|---|---|
| Volumen con nombre | Datos que deben sobrevivir reinicios (base, mensajes) | `docker compose down -v` (`make clean`) |
| *Bind mount* (ruta local) | Compartir archivos de tu Mac (scripts, código fuente) | Nunca (son tus archivos) |

El caso de `store-web` combina ambos: monta el código (`../store-web:/app`) para la recarga en
caliente, pero pone `node_modules` en un volumen aparte porque los binarios nativos de macOS no
funcionan en el Linux del contenedor.

## 8. `mem_limit` y la JVM

```yaml
mem_limit: 640m
environment:
  JAVA_TOOL_OPTIONS: -XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k
```

- La JVM moderna detecta el límite del contenedor; `MaxRAMPercentage=75` usa el 75 % para el heap.
- `UseSerialGC`: el recolector más simple y con menos memoria extra; ideal para un solo núcleo y
  heaps pequeños en desarrollo.
- `JAVA_TOOL_OPTIONS` lo lee cualquier JVM al arrancar, sin tocar el `ENTRYPOINT`.

## 9. Comandos que más usarás

| Comando | Qué hace |
|---|---|
| `docker compose up -d --wait svc` | Arranca en segundo plano y espera los healthchecks |
| `docker compose up -d --build --force-recreate svc` | Reconstruye y recrea aunque no haya cambios de config |
| `docker compose run --rm svc` | Ejecuta un contenedor de un solo uso y lo borra al terminar |
| `docker compose exec svc cmd` | Ejecuta un comando dentro de un contenedor que ya corre |
| `docker compose logs -f --tail=100 svc` | Sigue los logs |
| `docker compose down` / `down -v` | Detiene / detiene y borra volúmenes |

El [Makefile](04-makefile-y-env.md) envuelve todo esto.

## Para recordar

- 💡 Los contenedores se encuentran por **nombre de servicio**, nunca por IP.
- 💡 `depends_on` sin `condition` no espera a que el servicio esté **listo**.
- 💡 `$$` en compose.yml = `$` literal para el shell del contenedor.
- 💡 Volumen con nombre = datos; *bind mount* = tus archivos.

---

⬅️ [Guía de implementación](../README.md) · ➡️ [Oracle en docker-dev](02-oracle.md)
