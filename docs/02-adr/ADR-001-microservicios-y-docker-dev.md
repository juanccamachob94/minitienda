# ADR-001 · Microservicios en carpetas hermanas, orquestados por docker-dev

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- El sistema tiene responsabilidades claramente separadas: pedidos, inventario, notificaciones e
  interfaz. Cambian a ritmos distintos y tienen requisitos distintos (inventario necesita bloqueos
  fuertes; notificaciones tolera reintentos).
- El objetivo del proyecto incluye aprender comunicación asíncrona con Kafka, lo cual solo tiene
  sentido si hay varios procesos que se comunican.
- Cualquier persona debe poder levantar todo con un comando (RNF-08).
- La organización de referencia ya usa un repositorio orquestador (`docker-dev`) que levanta las
  aplicaciones hermanas con `make up` y elige cuáles con una variable `APPS`.

## Decisión

1. Dividiremos el backend en **cuatro servicios Spring Boot**: `order-service`,
   `inventory-service`, `notification-service` y `graphql-gateway`, más el frontend `store-web`.
2. Cada servicio vive en su **carpeta hermana**, con su propio `pom.xml`/`package.json` y su
   `Dockerfile`. No comparten código: si dos servicios usan el mismo evento, cada uno declara su
   propia copia del contrato.
3. Un proyecto **docker-dev** contiene el único `compose.yml`, un `Makefile` con atajos y los
   scripts de inicialización de la infraestructura (Oracle y Kafka).
4. Cada aplicación de Compose tiene un **profile** igual a su nombre; la variable `APPS` del `.env`
   decide cuáles se levantan.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Monolito modular** (un solo Spring Boot con paquetes por módulo) | Es lo más simple y lo recomendable para muchos sistemas reales de este tamaño. Pero no permitiría practicar comunicación entre procesos, grupos de consumo ni fallos parciales, que son objetivos del proyecto. |
| **Monorepo Maven multimódulo** | Facilita compartir código, pero tienta a compartir clases de dominio entre servicios (acoplamiento) y se aleja de la estructura de referencia. |
| **Kubernetes local (kind/minikube)** | Demasiada complejidad para un entorno de aprendizaje y demasiada memoria para un equipo de 8 GB. |
| **Compose dentro de cada servicio** | Cada repositorio tendría su propia copia de Oracle y Kafka; levantar el sistema completo sería tedioso y desperdiciaría memoria. |

## Consecuencias

**Positivas**
- Se aprende y se ve en acción la comunicación síncrona (REST) y asíncrona (Kafka).
- Cada servicio puede reiniciarse, escalarse o fallar sin tumbar a los demás.
- `APPS` permite levantar solo lo necesario y correr el resto desde el IDE.

**Negativas**
- Más piezas móviles: 7 contenedores y ~4.3 GB de RAM.
- **Consistencia eventual**: un pedido recién creado está PENDING durante ~1 segundo. La interfaz
  y las pruebas deben tolerarlo (ver [ADR-004](ADR-004-transactional-outbox.md)).
- Contratos duplicados (cada servicio tiene su record del evento). Se compensa documentando los
  contratos en un único lugar: [03-contratos-de-eventos.md](../03-tdd/03-contratos-de-eventos.md).
- Depurar un flujo implica mirar varios logs (`make logs`).

---

⬅️ [Índice de ADR](README.md) · ➡️ [ADR-002](ADR-002-oracle-y-logica-en-plsql.md)
