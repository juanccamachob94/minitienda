# TDD 1 · Arquitectura

## 1.1 Vista de contexto (C4 nivel 1)

```mermaid
flowchart TB
    C([Cliente]) -- navega --> S[MiniTienda]
    A([Administrador]) -- reabastece y consulta --> S
    S -- "envía correos (simulado)" --> M([Sistema de correo])
```

## 1.2 Vista de contenedores (C4 nivel 2)

```mermaid
flowchart LR
    subgraph browser[Navegador]
        WEB["store-web<br/>React 19 + Apollo<br/>:5173 (Vite)"]
    end

    subgraph services[Servicios Spring Boot 4]
        GW["graphql-gateway :8080<br/>BFF GraphQL + WebSocket"]
        ORD["order-service :8081<br/>REST · JPA · PL/SQL · Outbox"]
        INV["inventory-service :8082<br/>REST · JdbcClient · PL/SQL"]
        NOT["notification-service :8083<br/>Kafka consumer · REST"]
    end

    subgraph infra[Infraestructura]
        ORA[("Oracle 23ai Free<br/>FREEPDB1<br/>ORDERS · INVENTORY")]
        KAF{{"Kafka 4 (KRaft)<br/>:9092 / kafka:19092"}}
        KUI["Kafka UI :8090"]
    end

    WEB -->|"POST /graphql<br/>ws /graphql"| GW
    GW -->|REST| ORD & INV & NOT
    ORD -->|"GET /api/products?sku="| INV
    ORD --> ORA
    INV --> ORA
    ORD <-->|eventos| KAF
    INV <-->|eventos| KAF
    NOT -->|consume| KAF
    GW -->|consume| KAF
    KUI --> KAF
```

## 1.3 Responsabilidades y límites

| Servicio | Es dueño de | Expone | Consume | No hace |
|---|---|---|---|---|
| **order-service** | Esquema `ORDERS`: pedidos, líneas, historial, outbox | REST `/api/orders`, `/api/reports` | REST de inventario (precios); tópico `shop.inventory.results` | Decidir si hay stock |
| **inventory-service** | Esquema `INVENTORY`: productos, stock, reservas, movimientos | REST `/api/products` | Tópico `shop.orders.created` | Saber del cliente o de correos |
| **notification-service** | Bandeja en memoria (demo) | REST `/api/notifications` | `shop.orders.created`, `shop.orders.status-changed` | Escribir en ninguna base |
| **graphql-gateway** | Nada (sin estado persistente) | GraphQL `/graphql` (HTTP + WS), GraphiQL | REST de los 3 servicios; `shop.orders.status-changed` | Lógica de negocio |
| **store-web** | Carrito y email activo (en `localStorage`) | La interfaz | GraphQL del gateway | Hablar con otros servicios que no sean el gateway |

💡 **Regla de oro**: ningún servicio lee las tablas de otro. Si inventory-service necesita algo de
pedidos, llega por un **evento**; si order-service necesita precios, los **pide por REST**.

## 1.4 Estilos de comunicación: cuándo síncrono y cuándo asíncrono

| Interacción | Estilo | Por qué |
|---|---|---|
| order-service → inventory-service (precios) | **Síncrono** (REST) | Se necesita la respuesta **ahora** para poder crear el pedido |
| Reservar stock | **Asíncrono** (Kafka) | El cliente no tiene que esperarlo; si inventario está caído, el pedido igual se crea y se procesa después |
| Enviar correos | **Asíncrono** (Kafka) | Lento y poco fiable: no debe frenar nada |
| Gateway → servicios | **Síncrono** (REST) | Responde a una petición del usuario |
| Cambios de estado → navegador | **Push** (Kafka → WebSocket) | El servidor sabe cuándo cambia algo; el navegador no |

## 1.5 Despliegue local (docker-dev)

```mermaid
flowchart TB
    subgraph host[Tu Mac]
        B[Navegador] -->|5173| V
        IDE["IDE (opcional)"] -->|"1521 / 9092"| O & K
        subgraph net["Red Docker 'minitienda_default'"]
            O[oracle:1521]
            K[kafka:19092]
            KI[kafka-init<br/>crea tópicos y termina]
            KU[kafka-ui:8080]
            G[graphql-gateway:8080]
            OS[order-service:8081]
            IS[inventory-service:8082]
            NS[notification-service:8083]
            V[store-web:5173]
        end
    end
    V -->|proxy /graphql| G
```

| Puerto en tu Mac | Contenedor | Nota |
|---|---|---|
| 1521 | oracle | Service name `FREEPDB1` |
| 9092 | kafka | Listener `EXTERNAL`, anuncia `localhost:9092` |
| 8090 | kafka-ui | |
| 8080–8083 | servicios | |
| 5173 | store-web | Vite en modo desarrollo |

Dentro de la red de Docker los servicios se encuentran **por nombre** (`oracle`, `kafka`,
`inventory-service`...): Docker tiene un DNS interno. Por eso Kafka tiene dos listeners: los
contenedores usan `kafka:19092` y tu Mac usa `localhost:9092` (explicado en
[la guía de Kafka en docker-dev](../04-guia-implementacion/01-docker-dev/03-kafka.md)).

### Orden de arranque y dependencias

```mermaid
flowchart LR
    oracle -->|healthy| order-service & inventory-service
    kafka -->|healthy| kafka-init
    kafka-init -->|"completed successfully"| order-service & inventory-service & notification-service & graphql-gateway
```

Compose espera a que Oracle y Kafka estén **sanos** (healthcheck) y a que `kafka-init` termine con
código 0 antes de arrancar las apps (`depends_on` con `condition`).

## 1.6 Estructura interna de un servicio

Organización **por funcionalidad** (no por capa técnica): todo lo de pedidos junto.

```text
order-service/src/main/java/com/minitienda/orders/
├── OrderServiceApplication.java   ← @SpringBootApplication
├── config/        ← beans de infraestructura (Kafka, RestClient, propiedades)
├── order/         ← la funcionalidad "pedidos": controller, service, entidades, repo, PL/SQL
├── inventory/     ← cliente HTTP hacia inventory-service
├── outbox/        ← relay del outbox
├── events/        ← eventos consumidos y sus listeners
├── report/        ← reportes (REF CURSOR)
└── web/           ← manejo de errores HTTP
```

Capas dentro de una funcionalidad:

```mermaid
flowchart LR
    HTTP[HTTP / Kafka] --> C["Controller / Listener<br/>(entrada: valida y traduce)"]
    C --> S["Service<br/>(orquesta el caso de uso)"]
    S --> R["Repository / Procedures / Client<br/>(salida: base, PL/SQL, HTTP)"]
```

## 1.7 Requisitos no funcionales → mecanismo

| RNF | Mecanismo |
|---|---|
| RNF-01 Integridad | `CHECK (available >= 0)`, FKs, `UNIQUE (order_id, sku)` |
| RNF-02 Atomicidad | `@Transactional` + `SAVEPOINT` en PL/SQL + outbox en la misma transacción |
| RNF-03 Entrega garantizada | Transactional Outbox |
| RNF-04 Idempotencia | PK de `RESERVATIONS`, máquina de estados, `eventId` |
| RNF-05 Aislamiento de fallos | `DefaultErrorHandler` + DLT |
| RNF-06 Trazabilidad | Triggers `trg_orders_status_history` y `trg_stock_movements` |
| RNF-07 Desacoplamiento | Esquema por servicio, eventos, contratos JSON propios |
| RNF-08 Reproducibilidad | docker-dev + Flyway + datos iniciales en migración |
| RNF-09 Seguridad básica | Precio calculado en servidor; `allowed-origins` en WebSocket |

---

⬅️ [Índice del TDD](README.md) · ➡️ [2 · Modelo de datos](02-modelo-de-datos.md)
