# Atajos para levantar y diagnosticar MiniTienda en desarrollo.
ENV_FILE ?= .env
-include $(ENV_FILE)
export

COMPOSE := docker compose
INFRA		:= oracle kafka kafka-ui

.DEFAULT_GOAL	:= help
.PHONY: help infra down clean ps logs topics consume sql-orders sql-inventory

help: ## Muestra esta ayuda
				@grep -hE '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "	%-16s %s\n", $$1, $$2}'

infra: ## Levanta Oracle, Kafka y Kafka UI, y crea los tópicos
				$(COMPOSE) up -d --wait $(INFRA)
				$(COMPOSE) run --rm kafka-init

down: ## Detiene todo (conserva los datos)
				$(COMPOSE) down --remove-orphans

clean: ## Detiene todo y BORRA los datos (volúmenes)
				$(COMPOSE) down -v --remove-orphans

ps: ## Estado y salud de los contenedores
				$(COMPOSE) ps -a

logs: ## Logs en vivo (make logs SERVICE=kafka)
				$(COMPOSE) logs -f $(SERVICE)

topics: ## Describe los tópicos (particiones, líder, réplicas)
				$(COMPOSE) exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --describe

consume: ## Lee un tópico desde el principio (make consume TOPIC=shop.orders.created)
				$(COMPOSE) exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
								--topic $(TOPIC) --from-beginning \
								--property print.key=true --property print.partition=true --property print.headers=true

sql-orders: ## SQL*Plus en el esquema ORDERS
				$(COMPOSE) exec oracle sqlplus orders/orders_pwd@localhost/FREEPDB1

sql-inventory: ## SQL*Plus en el esquema INVENTORY
				$(COMPOSE) exec oracle sqlplus inventory/inventory_pwd@localhost/FREEPDB1
