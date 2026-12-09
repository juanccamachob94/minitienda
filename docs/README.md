# 📚 Curso práctico: Spring Boot, PL/SQL Oracle, Kafka, GraphQL y React

> Un solo proyecto, **MiniTienda**, que usa las cinco tecnologías juntas y de verdad.
> Cada pieza existe porque resuelve un problema real del sistema, no para "rellenar".

Este directorio es el **libro** del proyecto. Está escrito para leerse en orden, como un curso,
pero cada archivo también sirve como referencia rápida cuando vuelvas en unos meses.

---

## 🗺️ Mapa del curso

| Parte | Qué contiene | Para qué sirve |
|---|---|---|
| [00 · Introducción](00-introduccion/) | Qué vamos a construir, preparar el equipo, cómo estudiar | Orientarte antes de tocar código |
| [01 · Requerimiento](01-requerimiento/requerimiento.md) | El "qué" del negocio: historias de usuario y criterios de aceptación | Entender el problema |
| [02 · ADR](02-adr/) | Las decisiones de arquitectura y **por qué** se tomaron | Entender el "por qué" |
| [03 · TDD (Technical Design Document)](03-tdd/) | El diseño técnico: arquitectura, datos, eventos, APIs, flujos, errores | Entender el "cómo" en papel |
| [04 · Guía de implementación](04-guia-implementacion/) | Paso a paso por tecnología, en el orden en que se construye | Construirlo tú |
| [05 · Práctica](05-practica/) | Recorrido guiado, ejercicios, problemas reales, entrevistas, chuletas | Fijar y demostrar lo aprendido |

> **Nota sobre "TDD"**: en este curso TDD significa *Technical Design Document* (documento de
> diseño técnico), que es lo que acompaña a un requerimiento y a los ADR. Las pruebas
> automatizadas se tratan en [03-tdd/08-pruebas-y-observabilidad.md](03-tdd/08-pruebas-y-observabilidad.md)
> y en cada guía de tecnología.

---

## ⏱️ Planes de estudio

### Plan intensivo: 1 día (~9 horas)

Lees, ejecutas el proyecto ya hecho y experimentas. No escribes todo desde cero.

| Hora | Actividad |
|---|---|
| 0:00 – 0:30 | [Introducción](00-introduccion/01-que-vamos-a-construir.md) + [entorno](00-introduccion/02-preparar-el-entorno.md) + `make up` |
| 0:30 – 1:00 | [Requerimiento](01-requerimiento/requerimiento.md) + [ADR](02-adr/) (solo el resumen de cada uno) |
| 1:00 – 1:30 | [Recorrido guiado](05-practica/01-recorrido-guiado.md): ver un pedido viajar por todo el sistema |
| 1:30 – 3:30 | **Spring Boot** (prioridad 1): guías [01 a 05](04-guia-implementacion/02-spring-boot/) |
| 3:30 – 5:30 | **PL/SQL** (prioridad 2): guías [01 a 08](04-guia-implementacion/03-plsql-oracle/), ejecutando cada ejemplo en SQL*Plus |
| 5:30 – 7:00 | **Kafka** (prioridad 3): guías [01 a 06](04-guia-implementacion/04-kafka/) con `make consume` abierto |
| 7:00 – 8:00 | **GraphQL** (prioridad 4): guías [01 a 06](04-guia-implementacion/05-graphql/) en GraphiQL |
| 8:00 – 9:00 | **React** (prioridad 5): guías [01 a 08](04-guia-implementacion/06-react/) |

### Plan completo: 3 días (~8 horas por día)

Construyes todo tú, desde una carpeta vacía, siguiendo la guía de implementación, y usas el
código de este repositorio como "solucionario".

| Día | Mañana | Tarde |
|---|---|---|
| **1** | Introducción, requerimiento, ADR, TDD completo. **docker-dev** desde cero | **PL/SQL**: los esquemas de inventario y pedidos, probados en SQL*Plus |
| **2** | **Spring Boot**: inventory-service completo (REST + PL/SQL + Kafka) | **Spring Boot**: order-service (JPA, outbox, RestClient) y notification-service |
| **3** | **GraphQL**: graphql-gateway (queries, mutations, batch, suscripciones) | **React**: store-web + [ejercicios](05-practica/02-ejercicios.md) + [entrevista](05-practica/04-preguntas-de-entrevista.md) |

---

## 🧭 Índice completo

### 00 · Introducción
1. [Qué vamos a construir](00-introduccion/01-que-vamos-a-construir.md)
2. [Preparar el entorno](00-introduccion/02-preparar-el-entorno.md)
3. [Cómo estudiar este curso](00-introduccion/03-como-estudiar-este-curso.md)

### 01 · Requerimiento
- [Requerimiento de MiniTienda](01-requerimiento/requerimiento.md)

### 02 · Architecture Decision Records
- [Qué es un ADR y la plantilla](02-adr/README.md)
- [ADR-001 · Microservicios en carpetas hermanas orquestados por docker-dev](02-adr/ADR-001-microservicios-y-docker-dev.md)
- [ADR-002 · Oracle con reglas de negocio en PL/SQL](02-adr/ADR-002-oracle-y-logica-en-plsql.md)
- [ADR-003 · Kafka como bus de eventos](02-adr/ADR-003-kafka-como-bus-de-eventos.md)
- [ADR-004 · Patrón Transactional Outbox](02-adr/ADR-004-transactional-outbox.md)
- [ADR-005 · Consumidores idempotentes y Dead Letter Topics](02-adr/ADR-005-idempotencia-y-dlt.md)
- [ADR-006 · GraphQL como Backend For Frontend](02-adr/ADR-006-graphql-como-bff.md)
- [ADR-007 · React + Vite + Apollo Client](02-adr/ADR-007-react-vite-apollo.md)
- [ADR-008 · Flyway para versionar la base de datos](02-adr/ADR-008-flyway.md)
- [ADR-009 · Spring Boot 4 y Java 21](02-adr/ADR-009-spring-boot-4-java-21.md)

### 03 · Technical Design Document
1. [Arquitectura](03-tdd/01-arquitectura.md)
2. [Modelo de datos](03-tdd/02-modelo-de-datos.md)
3. [Contratos de eventos](03-tdd/03-contratos-de-eventos.md)
4. [API REST](03-tdd/04-api-rest.md)
5. [API GraphQL](03-tdd/05-api-graphql.md)
6. [Flujos (diagramas de secuencia)](03-tdd/06-flujos.md)
7. [Errores y resiliencia](03-tdd/07-errores-y-resiliencia.md)
8. [Pruebas y observabilidad](03-tdd/08-pruebas-y-observabilidad.md)

### 04 · Guía de implementación
- [Orden de construcción](04-guia-implementacion/README.md)
- **docker-dev**: [conceptos](04-guia-implementacion/01-docker-dev/01-conceptos-docker-compose.md) ·
  [Oracle](04-guia-implementacion/01-docker-dev/02-oracle.md) ·
  [Kafka](04-guia-implementacion/01-docker-dev/03-kafka.md) ·
  [Makefile y .env](04-guia-implementacion/01-docker-dev/04-makefile-y-env.md) ·
  [agregar las apps](04-guia-implementacion/01-docker-dev/05-agregar-las-apps.md)
- **Spring Boot**: [fundamentos](04-guia-implementacion/02-spring-boot/01-fundamentos.md) ·
  [crear el proyecto](04-guia-implementacion/02-spring-boot/02-crear-el-proyecto.md) ·
  [API REST](04-guia-implementacion/02-spring-boot/03-api-rest.md) ·
  [acceso a datos](04-guia-implementacion/02-spring-boot/04-acceso-a-datos.md) ·
  [JPA](04-guia-implementacion/02-spring-boot/05-jpa.md) ·
  [Flyway](04-guia-implementacion/02-spring-boot/06-flyway.md) ·
  [RestClient](04-guia-implementacion/02-spring-boot/07-restclient.md) ·
  [configuración, scheduling y actuator](04-guia-implementacion/02-spring-boot/08-configuracion-scheduling-actuator.md) ·
  [pruebas](04-guia-implementacion/02-spring-boot/09-pruebas.md) ·
  [Dockerfile](04-guia-implementacion/02-spring-boot/10-dockerfile.md)
- **PL/SQL**: [Oracle para desarrolladores](04-guia-implementacion/03-plsql-oracle/01-oracle-para-desarrolladores.md) ·
  [bloques y control](04-guia-implementacion/03-plsql-oracle/02-bloques-variables-control.md) ·
  [cursores y colecciones](04-guia-implementacion/03-plsql-oracle/03-cursores-colecciones-bulk.md) ·
  [excepciones](04-guia-implementacion/03-plsql-oracle/04-excepciones.md) ·
  [procedimientos, funciones y paquetes](04-guia-implementacion/03-plsql-oracle/05-procedimientos-funciones-paquetes.md) ·
  [triggers, vistas e identity](04-guia-implementacion/03-plsql-oracle/06-triggers-vistas-identity.md) ·
  [JSON](04-guia-implementacion/03-plsql-oracle/07-json-en-oracle.md) ·
  [transacciones y bloqueos](04-guia-implementacion/03-plsql-oracle/08-transacciones-y-bloqueos.md) ·
  [construir los esquemas](04-guia-implementacion/03-plsql-oracle/09-construir-los-esquemas.md) ·
  [llamar PL/SQL desde Java](04-guia-implementacion/03-plsql-oracle/10-plsql-desde-java.md)
- **Kafka**: [conceptos](04-guia-implementacion/04-kafka/01-conceptos.md) ·
  [la CLI en práctica](04-guia-implementacion/04-kafka/02-cli-en-practica.md) ·
  [productor](04-guia-implementacion/04-kafka/03-productor.md) ·
  [consumidor](04-guia-implementacion/04-kafka/04-consumidor.md) ·
  [errores, reintentos y DLT](04-guia-implementacion/04-kafka/05-errores-reintentos-dlt.md) ·
  [garantías, idempotencia y outbox](04-guia-implementacion/04-kafka/06-garantias-idempotencia-outbox.md)
- **GraphQL**: [conceptos](04-guia-implementacion/05-graphql/01-conceptos.md) ·
  [el esquema](04-guia-implementacion/05-graphql/02-esquema-sdl.md) ·
  [Spring for GraphQL](04-guia-implementacion/05-graphql/03-spring-for-graphql.md) ·
  [N+1 y @BatchMapping](04-guia-implementacion/05-graphql/04-n-mas-1-y-batchmapping.md) ·
  [errores](04-guia-implementacion/05-graphql/05-errores.md) ·
  [suscripciones](04-guia-implementacion/05-graphql/06-suscripciones.md)
- **React**: [fundamentos](04-guia-implementacion/06-react/01-fundamentos.md) ·
  [proyecto con Vite](04-guia-implementacion/06-react/02-proyecto-vite.md) ·
  [hooks](04-guia-implementacion/06-react/03-hooks.md) ·
  [estado global](04-guia-implementacion/06-react/04-estado-global-context-reducer.md) ·
  [React Router](04-guia-implementacion/06-react/05-react-router.md) ·
  [Apollo Client](04-guia-implementacion/06-react/06-apollo-client.md) ·
  [tiempo real](04-guia-implementacion/06-react/07-tiempo-real.md) ·
  [pruebas y build](04-guia-implementacion/06-react/08-pruebas-y-build.md)

### 05 · Práctica
1. [Recorrido guiado](05-practica/01-recorrido-guiado.md)
2. [Ejercicios](05-practica/02-ejercicios.md)
3. [Problemas reales y cómo se resolvieron](05-practica/03-problemas-reales.md)
4. [Preguntas de entrevista](05-practica/04-preguntas-de-entrevista.md)
5. [Chuletas](05-practica/05-chuletas.md)

---

## 🧩 Versiones usadas (diciembre de 2026)

| Tecnología | Versión |
|---|---|
| Java (Eclipse Temurin) | 21 LTS |
| Spring Boot / Spring Framework | 4.2.0 / 7.1 |
| Spring for GraphQL / Spring Kafka | 2.1 / 4.2 |
| Hibernate / Jackson | 7.4 / 3.1 |
| Oracle Database Free | 23ai (imagen `gvenzl/oracle-free:23-slim-faststart`) |
| Flyway | 12 |
| Apache Kafka | 4.4 (modo KRaft, sin ZooKeeper) |
| React / Vite / TypeScript | 19.3 / 8.4 / 7.0 |
| Apollo Client / React Router | 4.3 / 7 |
