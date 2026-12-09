#!/usr/bin/env bash
# Crea los tópicos de MiniTienda. Idempotente.
set -euo pipefail

BOOTSTRAP=kafka:19092
TOPICS_BIN=/opt/kafka/bin/kafka-topics.sh

create() {
  local name=$1 partitions=$2
  shift 2
  "$TOPICS_BIN" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$name" --partitions "$partitions" --replication-factor 1 "$@"
}

# Tópicos de negocio (los mensajes se guardan 7 días)
create shop.orders.created        3 --config retention.ms=604800000
create shop.orders.status-changed 3 --config retention.ms=604800000
create shop.inventory.results     3 --config retention.ms=604800000

# Death Letter Topics: aquí van los mensajes que no se pudieron procesar
create shop.orders.created-dlt          3
create shop.orders.status-changed-dlt   3
create shop.inventory.results-dlt       3

echo "Tópicos listos:"
"$TOPICS_BIN" --bootstrap-server "$BOOTSTRAP" --list
