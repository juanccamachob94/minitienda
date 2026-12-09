# docker-dev 4 · El Makefile y el archivo .env

## Por qué un Makefile

Los comandos de Compose son largos y fáciles de equivocar. Un `Makefile` les pone nombres cortos y
documentados (`make up`, `make logs order-service`) y concentra la lógica de "qué apps levantar".
`make` existe en cualquier Mac o Linux.

## El `.env`

```dotenv
APPS=order-service,inventory-service,notification-service,graphql-gateway,store-web
ORACLE_PORT=1521
KAFKA_PORT=9092
KAFKA_UI_PORT=8090
ORACLE_PASSWORD=oracle
```

- Compose lee `.env` automáticamente para sustituir `${VARIABLES}` en `compose.yml`.
- El Makefile también lo lee (`-include .env`).
- `.env` está en `.gitignore`; en git va `.env.example` como plantilla. Cada quien ajusta el suyo.

## El Makefile, bloque por bloque

### Cargar `.env` y convertir `APPS` en perfiles

```makefile
ENV_FILE ?= .env
-include $(ENV_FILE)     # "-" = no fallar si no existe
export                   # exporta todas las variables a los comandos

empty :=
space := $(empty) $(empty)
comma := ,
APP_LIST := $(subst $(comma),$(space),$(APPS))   # "a,b,c" -> "a b c"

export COMPOSE_PROFILES := $(APPS)               # Compose activa esos perfiles
```

`COMPOSE_PROFILES` es una variable que entiende Docker Compose: equivale a pasar `--profile a
--profile b`. Como cada app tiene un perfil con su nombre, **APPS decide qué apps existen**.

### Objetivos principales

```makefile
up: infra apps

infra:
	$(COMPOSE) up -d --wait $(INFRA)       # oracle kafka kafka-ui, esperando healthchecks
	$(COMPOSE) run --rm kafka-init         # crea tópicos y se borra

apps:
	$(COMPOSE) up -d --build --wait $(APP_LIST)
```

- `up: infra apps` declara **dependencias**: `make up` ejecuta `infra` y luego `apps`.
- ⚠️ Las recetas de Make se indentan con **TAB**, no con espacios. Con espacios: `missing separator`.

### Argumentos posicionales: `make restart order-service`

Make no tiene argumentos; todo lo que escribes son "objetivos". El truco:

```makefile
RESTART_SEL := $(if $(filter restart,$(MAKECMDGOALS)),$(filter-out restart,$(MAKECMDGOALS)))

ifeq ($(RESTART_SEL),)
restart: down up                  # sin argumentos: todo
else
restart:
	$(COMPOSE) up -d --build --force-recreate --wait $(RESTART_SEL)
$(RESTART_SEL):                   # convierte "order-service" en un objetivo que no hace nada
	@:
endif
```

`MAKECMDGOALS` contiene todo lo escrito (`restart order-service`). Si incluye `restart`, el resto
son los servicios. Se declara cada uno como objetivo vacío (`@:` es el comando "no hacer nada")
para que Make no se queje de que no sabe construir `order-service`.

### Atajos de diagnóstico

| Comando | Qué ejecuta |
|---|---|
| `make ps` | Estado y salud |
| `make logs [apps]` | Logs en vivo |
| `make topics` | `kafka-topics.sh --describe` |
| `make groups` | `kafka-consumer-groups.sh --describe --all-groups` (lag de cada grupo) |
| `make consume TOPIC=x` | Lee un tópico desde el principio con clave, partición y cabeceras |
| `make sql-orders` / `make sql-inventory` | SQL*Plus en cada esquema |
| `make test` | Pruebas Java en un contenedor Maven (con caché `minitienda_m2`) |
| `make smoke` | Prueba de punta a punta |
| `make help` | Lista todo (lee los comentarios `## ...` de cada objetivo) |

### `make help` autodocumentado

```makefile
help: ## Muestra esta ayuda
	@grep -E '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-16s %s\n", $$1, $$2}'
```

Busca líneas `objetivo: ## descripción` y las imprime. En Make, `$$` es un `$` literal para el shell.

## 🧪 Compruébalo

```bash
make help
APPS=inventory-service make up    # ⚠️ NO funciona: el .env pisa la variable de entorno
make up APPS=inventory-service    # ✅ en la línea de comandos SÍ tiene prioridad sobre el .env
```

Prioridad de variables en Make: línea de comandos > archivo (`.env` incluido) > entorno.

---

⬅️ [Kafka](03-kafka.md) · ➡️ [Agregar las apps](05-agregar-las-apps.md)
