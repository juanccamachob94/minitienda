# Atajos para levantar y diagnosticar MiniTienda en desarrollo.
ENV_FILE ?= .env
-include $(ENV_FILE)
export

COMPOSE := docker compose
INFRA		:= oracle kafka kafka-ui

# APPS (en .env) decide qué apps existen: "a,b" -> perfiles de Compose y lista "a b"
empty :=
space := $(empty) $(empty)
comma := ,
APP_LIST := $(subst $(comma),$(space),$(APPS))
export COMPOSE_PROFILES := $(APPS)

.DEFAULT_GOAL	:= help
.PHONY: help up infra apps restart down clean ps logs topics groups consume sql-orders sql-inventory

help: ## Muestra esta ayuda
	@grep -hE '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "	%-16s %s\n", $$1, $$2}'

up: infra apps ## Levanta todo: infraestructura y apps de APPS

infra: ## Levanta Oracle, Kafka y Kafka UI, y crea los tópicos
	$(COMPOSE) up -d --wait $(INFRA)
	$(COMPOSE) run --rm kafka-init

apps: ## Construye y levanta las apps de APPS (espera a que estén healthy)
	$(COMPOSE) up -d --build --wait $(APP_LIST)

# make restart              -> down + up de todo
# make restart <servicio>   -> reconstruye y recrea solo ese servicio
RESTART_SEL := $(if $(filter restart,$(MAKECMDGOALS)),$(filter-out restart,$(MAKECMDGOALS)))

ifeq ($(RESTART_SEL),)
restart: down up ## Reinicia todo, o solo un servicio (make restart inventory-service)
else
restart:
	$(COMPOSE) up -d --build --force-recreate --wait $(RESTART_SEL)
$(RESTART_SEL):
	@:
endif

down: ## Detiene todo (conserva los datos)
	$(COMPOSE) down --remove-orphans

clean: ## Detiene todo y BORRA los datos (volúmenes)
	$(COMPOSE) down -v --remove-orphans

ps: ## Estado y salud de los contenedores
	$(COMPOSE) ps -a

logs: ## Logs en vivo (make logs SERVICE=inventory-service)
	$(COMPOSE) logs -f $(SERVICE)

topics: ## Describe los tópicos (particiones, líder, réplicas)
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --describe

groups: ## Grupos de consumidores con su LAG
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:19092 --describe --all-groups

consume: ## Lee un tópico desde el principio (make consume TOPIC=shop.orders.created)
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
		--topic $(TOPIC) --from-beginning \
		--property print.key=true --property print.partition=true --property print.headers=true

sql-orders: ## SQL*Plus en el esquema ORDERS
	$(COMPOSE) exec oracle sqlplus orders/orders_pwd@localhost/FREEPDB1

sql-inventory: ## SQL*Plus en el esquema INVENTORY
	$(COMPOSE) exec oracle sqlplus inventory/inventory_pwd@localhost/FREEPDB1
