# ADR-008 · Flyway para versionar los esquemas de base de datos

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- Las tablas, vistas, triggers y paquetes PL/SQL son **código**: deben estar en git, revisarse y
  aplicarse igual en todos los entornos.
- Una persona nueva debe obtener la base correcta solo con arrancar (RNF-08).
- Cada servicio es dueño de su esquema.

## Decisión

1. Cada servicio con base de datos incluye **Flyway** (`spring-boot-starter-flyway` +
   `flyway-database-oracle`). Al arrancar, Spring Boot ejecuta las migraciones pendientes **antes**
   de que la aplicación reciba tráfico.
2. Los scripts viven en `src/main/resources/db/migration` con nombre `V<n>__<descripcion>.sql`.
   Flyway registra lo aplicado en la tabla `flyway_schema_history` del esquema.
3. **Nunca se edita una migración ya aplicada** (Flyway detecta el cambio por *checksum* y se niega
   a arrancar). Los cambios van en una migración nueva.
4. Los bloques PL/SQL terminan con `/` en una línea sola (convención de SQL*Plus que Flyway entiende).
5. Hibernate usa `ddl-auto: validate`: **comprueba** que las entidades coincidan con las tablas,
   pero **nunca** las modifica.
6. Lo que no pertenece a un servicio (crear usuarios y permisos) lo hace docker-dev con un script de
   inicialización como SYS (`oracle/initdb/01-schemas.sql`).

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Liquibase** | Igual de válido; más flexible (XML/YAML, *rollback*). Flyway es más simple con SQL plano, que es lo que queremos para practicar PL/SQL. |
| **`ddl-auto: update` de Hibernate** | No crea paquetes ni triggers, no versiona, puede hacer cambios destructivos. Nunca en producción. |
| **Scripts manuales en una carpeta** | Nadie sabe qué se aplicó dónde. |

## Consecuencias

**Positivas**: la base se reconstruye idéntica con `make clean && make up`; el historial de cambios
de la base está en git; Hibernate avisa si una entidad no coincide con la tabla.

**Negativas**: la versión gratuita de Flyway no tiene "undo": para revertir se escribe otra
migración. Un error en una migración de DDL en Oracle deja el cambio a medias (el DDL hace COMMIT
implícito), así que conviene probar los scripts en SQL*Plus antes de comprometerlos.

---

⬅️ [ADR-007](ADR-007-react-vite-apollo.md) · ➡️ [ADR-009](ADR-009-spring-boot-4-java-21.md)
