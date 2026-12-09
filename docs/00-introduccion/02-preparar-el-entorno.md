# 02 · Preparar el entorno

## Qué necesitas

| Herramienta | Para qué | Obligatoria |
|---|---|---|
| **Docker** (OrbStack o Docker Desktop) con Compose v2 | Correr Oracle, Kafka y las apps | ✅ |
| **make** | Atajos de docker-dev (viene con las Command Line Tools de macOS) | ✅ |
| **Java 21** (JDK) | Correr los servicios desde el IDE | Solo para el modo IDE |
| **Node 22** | Correr el frontend fuera de Docker | Solo para el modo IDE |
| **IntelliJ IDEA** o **VS Code** | Editar y depurar | Recomendada |
| **DBeaver** o **SQL Developer** | Explorar Oracle con interfaz gráfica | Opcional (`make sql-orders` alcanza) |

> **¿Y Maven?** No hace falta instalarlo. Cada servicio trae el **Maven Wrapper** (`./mvnw`), un
> script que descarga la versión correcta de Maven la primera vez. Dentro de Docker se usa la
> imagen oficial `maven`. Por eso este proyecto funciona aunque tu equipo no tenga Maven.

### Memoria: el recurso crítico

Medido en este proyecto:

| Contenedor | Memoria aproximada |
|---|---|
| Oracle 23ai Free | 2.1 GB |
| Kafka | 0.4 GB |
| Kafka UI | 0.25 GB |
| Cada servicio Spring Boot (x4) | 0.27 – 0.38 GB |
| store-web (Vite) | 0.15 GB |
| **Total** | **≈ 4.3 GB** |

Con un equipo de **8 GB** funciona, pero cierra lo que no uses. En Docker Desktop asigna al menos
**6 GB** a la máquina virtual (Settings → Resources). OrbStack ajusta la memoria solo.

Si vas a correr un servicio desde el IDE, **quítalo de `APPS`** en `docker-dev/.env` para no
tenerlo dos veces.

## Verificar las herramientas

```bash
docker --version          # Docker 25 o superior
docker compose version    # Compose v2
make --version
java -version             # 21 (solo modo IDE)
node -v                   # v22 (solo modo IDE)
```

## Primer arranque

```bash
cd docker-dev
cp .env.example .env      # configuración local (no se sube a git)
make up                   # ~2 minutos la primera vez (descarga imágenes y compila)
make smoke                # prueba de punta a punta
```

Si `make smoke` termina con `Todo OK ✅`, tu entorno está listo. Abre http://localhost:5173.

### Qué hace `make up` (resumen)

1. Levanta **Oracle**, **Kafka** y **Kafka UI** y espera a que estén sanos (`--wait`).
2. Ejecuta `kafka-init`, que crea los tópicos.
3. Construye las imágenes de las apps listadas en `APPS` y las arranca, esperando sus healthchecks.
4. Al arrancar, cada servicio con base de datos aplica sus migraciones **Flyway**: crea tablas,
   vistas, triggers y paquetes PL/SQL en su esquema.

## Los dos modos de trabajo

### Modo 1: todo en Docker (para mirar y experimentar)

```bash
make up                          # todo
make restart order-service       # recompila y reinicia solo ese servicio tras un cambio
make logs order-service          # sigue sus logs
```

### Modo 2: infraestructura en Docker, tu servicio en el IDE (para desarrollar)

Es el modo más cómodo para programar: el IDE compila en segundos, puedes poner *breakpoints* y
Spring DevTools reinicia la app al guardar.

```bash
# 1. En docker-dev/.env quita el servicio de APPS, por ejemplo:
#    APPS=inventory-service,notification-service,graphql-gateway,store-web
make up

# 2. Corre el servicio desde su carpeta (o con el botón ▶ del IDE)
cd ../order-service
./mvnw spring-boot:run
```

¿Cómo encuentra Oracle y Kafka? Los `application.yml` usan valores por defecto que apuntan a
`localhost` (`jdbc:oracle:thin:@localhost:1521/FREEPDB1`, `localhost:9092`). Dentro de Docker,
`compose.yml` los sobrescribe con variables de entorno (`DB_URL`, `KAFKA_BOOTSTRAP_SERVERS`).
Esto se explica en [la guía de configuración](../04-guia-implementacion/02-spring-boot/08-configuracion-scheduling-actuator.md).

> ⚠️ Un detalle de red: si corres `graphql-gateway` en Docker y `order-service` en tu Mac, el
> gateway buscará `http://order-service:8081`, que ya no existe en la red de Docker. Regla
> práctica: corre en el IDE **los servicios del extremo** que estés tocando, o corre en el IDE
> también a quien lo llama.

Para el frontend en modo IDE:

```bash
cd store-web
npm install
npm run dev        # http://localhost:5173 (con proxy a localhost:8080)
```

## Conectarse a Oracle con una herramienta gráfica

| Campo | Valor |
|---|---|
| Host | `localhost` |
| Puerto | `1521` |
| Service name (¡no SID!) | `FREEPDB1` |
| Usuario / contraseña | `orders` / `orders_pwd` o `inventory` / `inventory_pwd` |
| Administrador | `system` / `oracle` |

## Comandos de emergencia

```bash
make down      # detiene todo, conserva datos
make clean     # detiene todo y BORRA datos (Oracle y Kafka vuelven a cero)
make ps        # qué está corriendo y si está sano
```

Si algo se ve raro, `make clean && make up` te devuelve a un estado conocido. Más casos en
[Problemas reales](../05-practica/03-problemas-reales.md).

---

⬅️ Anterior: [Qué vamos a construir](01-que-vamos-a-construir.md) · ➡️ Siguiente: [Cómo estudiar este curso](03-como-estudiar-este-curso.md)
