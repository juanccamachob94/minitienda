# 01 · Qué vamos a construir

## La idea en una frase

**MiniTienda** es una tienda en línea mínima donde un cliente arma un carrito, hace un pedido, y
el sistema —sin que el cliente espere— revisa el inventario, confirma o rechaza el pedido, le
manda un correo y actualiza la pantalla **en vivo**.

Es pequeña a propósito: cabe en tu cabeza. Pero tiene los problemas de un sistema real:
varios servicios que deben ponerse de acuerdo, datos que no pueden corromperse, mensajes que
pueden llegar dos veces y una interfaz que debe enterarse de lo que pasa en el servidor.

## Por qué este proyecto enseña las cinco tecnologías

Cada tecnología aparece porque resuelve un problema concreto del sistema:

| Problema real | Tecnología que lo resuelve | Dónde lo verás |
|---|---|---|
| Necesitamos servicios HTTP robustos, configurables, con acceso a datos y pruebas | **Spring Boot** | Los 4 servicios Java |
| Dos clientes compran la última unidad al mismo tiempo: solo uno debe ganarla | **PL/SQL** (`SELECT ... FOR UPDATE`, transacciones) | `PKG_INVENTORY.RESERVE_STOCK` |
| Crear un pedido no debe esperar a que inventario y correo terminen | **Kafka** (comunicación asíncrona por eventos) | Tópicos `shop.*` |
| El frontend necesita datos de 3 servicios en una sola llamada y ver cambios en vivo | **GraphQL** (BFF + suscripciones) | `graphql-gateway` |
| El usuario necesita una interfaz que reaccione a datos que cambian | **React** | `store-web` |

## La arquitectura en un dibujo

```mermaid
flowchart LR
    subgraph Navegador
        WEB[store-web<br/>React + Apollo]
    end

    subgraph Backend
        GW[graphql-gateway<br/>:8080]
        ORD[order-service<br/>:8081]
        INV[inventory-service<br/>:8082]
        NOT[notification-service<br/>:8083]
    end

    subgraph Infraestructura
        ORA[(Oracle 23ai<br/>esquemas ORDERS e INVENTORY)]
        K{{Kafka}}
    end

    WEB -- "GraphQL HTTP + WebSocket" --> GW
    GW -- REST --> ORD
    GW -- REST --> INV
    GW -- REST --> NOT
    ORD -- "REST (precios)" --> INV
    ORD -- "JDBC + PL/SQL" --> ORA
    INV -- "JDBC + PL/SQL" --> ORA
    ORD -- "orders.created<br/>orders.status-changed" --> K
    K -- orders.created --> INV
    INV -- inventory.results --> K
    K -- inventory.results --> ORD
    K -- "orders.*" --> NOT
    K -- orders.status-changed --> GW
```

### Los componentes

| Componente | Responsabilidad | Tecnologías clave |
|---|---|---|
| **store-web** | Interfaz: catálogo, carrito, pedidos, correos, admin | React 19, React Router, Apollo Client |
| **graphql-gateway** | Una sola API para el frontend. Junta datos de los servicios y empuja eventos en vivo | Spring for GraphQL, WebSocket, Kafka consumer |
| **order-service** | Crea pedidos y lleva su ciclo de vida (PENDING → CONFIRMED/REJECTED) | Spring MVC, JPA, PL/SQL, Outbox, Kafka |
| **inventory-service** | Catálogo y stock. Reserva unidades sin vender dos veces la misma | Spring MVC, JdbcClient, PL/SQL, Kafka |
| **notification-service** | "Envía" correos (simulados) cuando pasa algo con un pedido | Kafka consumer con concurrencia, reintentos y DLT |
| **docker-dev** | Levanta todo con un comando | Docker Compose, Make |
| **Oracle** | Guarda los datos. Contiene la lógica crítica en paquetes PL/SQL | Oracle 23ai Free |
| **Kafka** | Transporta los eventos entre servicios | Apache Kafka 4 (KRaft) |

## El viaje de un pedido (la historia que vas a ver mil veces)

1. **Ana** abre `http://localhost:5173`, agrega un teclado al carrito y pulsa *Confirmar*.
2. React envía la **mutación GraphQL** `placeOrder` al **gateway**.
3. El gateway llama por **REST** a `order-service`: `POST /api/orders`.
4. `order-service` pregunta los **precios** a `inventory-service` (REST, síncrono: el precio lo
   decide el servidor, nunca el navegador).
5. `order-service` llama a la función **PL/SQL** `PKG_ORDERS.CREATE_ORDER`, que en **una sola
   transacción** inserta el pedido (PENDING), sus líneas y un evento en la tabla **outbox**.
6. Ana recibe de inmediato su pedido en estado **PENDING**. La pantalla dice "esperando…".
7. Medio segundo después, el **OutboxPublisher** de `order-service` lee la tabla outbox y publica
   el evento `OrderCreated` en el tópico **Kafka** `shop.orders.created`.
8. Dos servicios **distintos** leen ese mismo evento (cada uno en su propio *consumer group*):
   - `inventory-service` llama a `PKG_INVENTORY.RESERVE_STOCK`, que **bloquea** las filas de
     stock, comprueba que alcance y descuenta. Publica `RESERVED` o `REJECTED` en
     `shop.inventory.results`.
   - `notification-service` "envía" el correo *"Recibimos tu pedido #1"*.
9. `order-service` lee el resultado y llama a `PKG_ORDERS.CHANGE_STATUS`, que cambia el estado a
   **CONFIRMED** (o **REJECTED**) y deja otro evento en el outbox: `OrderStatusChanged`.
10. Ese evento llega a `shop.orders.status-changed`, donde lo leen:
    - `notification-service`: correo *"¡Tu pedido está confirmado!"*.
    - `graphql-gateway`: lo **empuja por WebSocket** a la suscripción GraphQL.
11. La pantalla de Ana cambia sola de **Pendiente** a **Confirmado**. 🎉

Todo esto ocurre en aproximadamente **un segundo**. En el [recorrido guiado](../05-practica/01-recorrido-guiado.md)
lo observarás paso a paso en los logs, en Kafka UI y en la base de datos.

## Estructura de carpetas

```text
mini-shop/
├── docs/                  ← este libro
├── docker-dev/            ← orquestador: compose.yml, Makefile, init de Oracle y Kafka
├── order-service/         ← Spring Boot (puerto 8081)
├── inventory-service/     ← Spring Boot (puerto 8082)
├── notification-service/  ← Spring Boot (puerto 8083)
├── graphql-gateway/       ← Spring Boot + GraphQL (puerto 8080)
└── store-web/             ← React + Vite (puerto 5173)
```

Las aplicaciones son **carpetas hermanas** de `docker-dev`, igual que en los proyectos reales donde
cada microservicio tiene su repositorio y un repositorio aparte sabe cómo levantarlos juntos
(ver [ADR-001](../02-adr/ADR-001-microservicios-y-docker-dev.md)).

## Puertos para recordar

| URL | Qué es |
|---|---|
| http://localhost:5173 | La tienda (React) |
| http://localhost:8080/graphiql | GraphiQL: IDE para probar GraphQL |
| http://localhost:8090 | Kafka UI: ver tópicos, mensajes y grupos |
| http://localhost:8081/api/orders | REST de pedidos |
| http://localhost:8082/api/products | REST de inventario |
| http://localhost:8083/api/notifications | REST de notificaciones |
| `localhost:1521/FREEPDB1` | Oracle (usuarios `orders` / `inventory`) |
| `localhost:9092` | Kafka (para apps que corren en tu Mac) |

---

➡️ Siguiente: [Preparar el entorno](02-preparar-el-entorno.md)
