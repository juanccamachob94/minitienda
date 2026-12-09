# Guía de implementación

Esta parte del libro te lleva a **construir MiniTienda** (o a entender a fondo cómo está construida).
Está separada por tecnología, pero se construye en un orden concreto porque unas piezas dependen
de otras.

## Orden de construcción y por qué

```mermaid
flowchart LR
    A["1 · docker-dev<br/>Oracle + Kafka"] --> B["2 · Esquema INVENTORY<br/>PL/SQL"]
    B --> C["3 · inventory-service<br/>Spring Boot + Kafka consumer/producer"]
    A --> D["4 · Esquema ORDERS<br/>PL/SQL"]
    C --> E["5 · order-service<br/>JPA + outbox + RestClient"]
    D --> E
    E --> F["6 · notification-service<br/>consumidor con DLT"]
    E --> G["7 · graphql-gateway<br/>GraphQL + suscripciones"]
    G --> H["8 · store-web<br/>React + Apollo"]
```

1. **Infraestructura primero**: sin Oracle y Kafka no se puede probar nada.
2. **El esquema antes que el servicio**: escribes el PL/SQL y lo pruebas en SQL*Plus. Cuando llegues
   a Java, ya sabes que la base funciona y que cualquier error está en Java.
3. **inventory-service antes que order-service**: order-service le pide precios por REST.
4. **Los consumidores puros al final del backend** (notification-service).
5. **El gateway cuando ya existen las APIs** que va a unir.
6. **El frontend al final**: necesita el gateway.

## Cómo leer cada guía

Cada tecnología tiene una carpeta. Los primeros capítulos son **conceptos** (con ejemplos mínimos
para ejecutar) y los siguientes **aplican** esos conceptos al proyecto, archivo por archivo.

| Carpeta | Capítulos | Tiempo estimado |
|---|---|---|
| [01-docker-dev](01-docker-dev/) | 5 | 1 h |
| [02-spring-boot](02-spring-boot/) | 10 | 4–6 h |
| [03-plsql-oracle](03-plsql-oracle/) | 10 | 3–5 h |
| [04-kafka](04-kafka/) | 6 | 2–3 h |
| [05-graphql](05-graphql/) | 6 | 2 h |
| [06-react](06-react/) | 8 | 2–3 h |

## Checklist de construcción desde cero

Marca cada paso al terminarlo. Entre paréntesis, la guía donde se explica.

- [ ] `docker-dev/compose.yml` con oracle, kafka, kafka-init, kafka-ui ([01-docker-dev](01-docker-dev/))
- [ ] `oracle/initdb/01-schemas.sql` y `kafka/create-topics.sh`
- [ ] `Makefile`, `.env.example`, `make infra` funciona
- [ ] Migraciones de INVENTORY probadas en SQL*Plus ([03-plsql 09](03-plsql-oracle/09-construir-los-esquemas.md))
- [ ] inventory-service: pom, application.yml, catálogo REST ([02-spring-boot 02-04](02-spring-boot/))
- [ ] inventory-service: reserva con SimpleJdbcCall + listener + publisher ([04-kafka 03-05](04-kafka/))
- [ ] Migraciones de ORDERS probadas en SQL*Plus
- [ ] order-service: JPA, PL/SQL, RestClient, outbox, listener ([02-spring-boot 05-08](02-spring-boot/))
- [ ] notification-service ([04-kafka 04-05](04-kafka/))
- [ ] graphql-gateway ([05-graphql](05-graphql/))
- [ ] store-web ([06-react](06-react/))
- [ ] `make clean && make up && make smoke` → `Todo OK ✅`

---

⬅️ [TDD](../03-tdd/README.md) · ➡️ [docker-dev: conceptos](01-docker-dev/01-conceptos-docker-compose.md)
