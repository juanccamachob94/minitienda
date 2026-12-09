# Architecture Decision Records (ADR)

## Qué es un ADR

Un **ADR** es un documento corto que registra **una** decisión de arquitectura importante: qué se
decidió, en qué contexto, qué alternativas había y qué consecuencias (buenas y malas) trae.

¿Por qué escribirlos?

- **Memoria del equipo**: dentro de un año nadie recordará por qué se eligió Kafka y no RabbitMQ.
  Sin ADR, la decisión parece capricho y alguien la revierte sin entender el riesgo.
- **Decisiones mejores**: escribir las alternativas y sus desventajas obliga a pensarlas.
- **Incorporación rápida**: una persona nueva lee 10 ADR y entiende el sistema en una hora.

Reglas prácticas:

1. Un ADR = una decisión.
2. Son **inmutables**: si la decisión cambia, se escribe un ADR nuevo que **reemplaza** al anterior
   (y el viejo pasa a estado "Reemplazado por ADR-0XX"). Así se conserva la historia.
3. Cortos: si ocupa más de dos pantallas, probablemente son dos decisiones.
4. Siempre incluyen las **consecuencias negativas**. Toda decisión tiene costos; ocultarlos es
   engañarse.

## Plantilla (formato de Michael Nygard, ampliado)

```markdown
# ADR-0XX · Título en forma de decisión

- **Estado**: Propuesto | Aceptado | Reemplazado por ADR-0YY
- **Fecha**: AAAA-MM-DD

## Contexto
¿Qué problema o fuerza obliga a decidir? Hechos, no opiniones.

## Decisión
Lo que haremos, en voz activa: "Usaremos X para Y".

## Alternativas consideradas
Cada una con por qué NO se eligió.

## Consecuencias
Positivas, negativas y riesgos. Qué tendremos que hacer por haber decidido esto.
```

## Índice

| ADR | Decisión | Estado |
|---|---|---|
| [ADR-001](ADR-001-microservicios-y-docker-dev.md) | Microservicios en carpetas hermanas, orquestados por docker-dev | Aceptado |
| [ADR-002](ADR-002-oracle-y-logica-en-plsql.md) | Oracle con esquema por servicio y reglas críticas en PL/SQL | Aceptado |
| [ADR-003](ADR-003-kafka-como-bus-de-eventos.md) | Kafka como bus de eventos entre servicios | Aceptado |
| [ADR-004](ADR-004-transactional-outbox.md) | Patrón Transactional Outbox para publicar eventos | Aceptado |
| [ADR-005](ADR-005-idempotencia-y-dlt.md) | Consumidores idempotentes, reintentos y Dead Letter Topics | Aceptado |
| [ADR-006](ADR-006-graphql-como-bff.md) | GraphQL como Backend For Frontend con suscripciones | Aceptado |
| [ADR-007](ADR-007-react-vite-apollo.md) | React + Vite + Apollo Client en el frontend | Aceptado |
| [ADR-008](ADR-008-flyway.md) | Flyway para versionar los esquemas de base de datos | Aceptado |
| [ADR-009](ADR-009-spring-boot-4-java-21.md) | Spring Boot 4 sobre Java 21 | Aceptado |

---

⬅️ Anterior: [Requerimiento](../01-requerimiento/requerimiento.md) · ➡️ Siguiente: [ADR-001](ADR-001-microservicios-y-docker-dev.md)
