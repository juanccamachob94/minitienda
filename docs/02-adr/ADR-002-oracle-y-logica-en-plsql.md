# ADR-002 · Oracle con un esquema por servicio y reglas críticas en PL/SQL

- **Estado**: Aceptado
- **Fecha**: 2026-12-08

## Contexto

- La regla más crítica del negocio es **no sobrevender** (HU-04, RNF-01). Requiere bloquear filas,
  validar y descontar de forma atómica, incluso con pedidos simultáneos.
- El equipo trabaja en un entorno empresarial donde Oracle y PL/SQL son estándar y existe mucha
  lógica en paquetes.
- Cada microservicio debe ser dueño de sus datos (RNF-07).
- Hay una versión gratuita, **Oracle Database 23ai Free**, con imagen Docker que funciona en Apple
  Silicon (`gvenzl/oracle-free`).

## Decisión

1. Usaremos **una instancia de Oracle 23ai Free** con **un esquema (usuario) por servicio**:
   `ORDERS` para order-service e `INVENTORY` para inventory-service. Ningún servicio tiene permisos
   sobre el esquema del otro.
2. Las **reglas de negocio críticas y transaccionales** vivirán en **paquetes PL/SQL**:
   - `PKG_INVENTORY.RESERVE_STOCK`: reserva todo-o-nada con `SELECT ... FOR UPDATE`.
   - `PKG_ORDERS.CREATE_ORDER` y `CHANGE_STATUS`: creación atómica y máquina de estados.
3. **La transacción la controla Java** (Spring `@Transactional`). Los paquetes **no hacen COMMIT**;
   solo usan `SAVEPOINT`/`ROLLBACK TO` para deshacer su propio trabajo parcial.
4. Los paquetes señalan errores de negocio con `RAISE_APPLICATION_ERROR` en el rango
   `-20001..-20999`, y Java los traduce a excepciones de dominio.
5. Las **lecturas** se hacen desde Java: JPA en order-service (para aprender JPA) y `JdbcClient`
   en inventory-service (para comparar estilos).
6. La integridad mínima se garantiza con **restricciones declarativas** (`CHECK`, `FOREIGN KEY`,
   `UNIQUE`), no solo con código.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| **Toda la lógica en Java** (JPA con bloqueo pesimista `@Lock`) | Totalmente válido y común. Se descartó porque el objetivo es dominar PL/SQL, y porque en sistemas Oracle reales la lógica crítica suele estar en paquetes. En el [ejercicio 5](../05-practica/02-ejercicios.md) se implementa la alternativa en Java para comparar. |
| **Una base por servicio (dos contenedores Oracle)** | Más "puro", pero cada Oracle consume ~2 GB. Los esquemas separados dan el mismo aislamiento lógico. |
| **PostgreSQL** | Excelente y ligero, pero no cumple el objetivo de aprender PL/SQL. |
| **Un solo esquema compartido** | Acopla los servicios a través de las tablas: el error clásico de los "microservicios con base compartida". |

## Consecuencias

**Positivas**
- La regla de no sobreventa está en un único lugar, cerca de los datos, y funciona igual sin
  importar quién llame (Java, SQL*Plus, otro sistema).
- Menos viajes de red entre Java y la base: una llamada hace todo el trabajo.
- Restricciones `CHECK` y triggers dan una red de seguridad aunque el código tenga bugs.

**Negativas**
- La lógica queda repartida entre dos lenguajes; hay que saber dónde buscar.
- Las pruebas de PL/SQL requieren una base real (aquí se prueba en SQL*Plus y con la prueba de humo;
  en proyectos grandes se usa utPLSQL).
- Dependencia fuerte de Oracle (cambiar de base implicaría reescribir los paquetes).
- Detalles de integración Java↔Oracle que hay que conocer (ver
  [Problemas reales](../05-practica/03-problemas-reales.md): ORA-18716, `getErrorCode`, etc.).

---

⬅️ [ADR-001](ADR-001-microservicios-y-docker-dev.md) · ➡️ [ADR-003](ADR-003-kafka-como-bus-de-eventos.md)
