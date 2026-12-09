# Spring Boot 6 · Migraciones con Flyway

> El porqué está en [ADR-008](../../02-adr/ADR-008-flyway.md). Aquí, el cómo.

## Cómo funciona

1. Al arrancar, Spring Boot ve Flyway en el classpath y un `DataSource`, y ejecuta las
   migraciones **antes** de crear el resto de beans que usan la base (JPA incluido).
2. Flyway busca archivos en `src/main/resources/db/migration`.
3. Consulta la tabla `flyway_schema_history` del esquema para saber cuáles ya se aplicaron.
4. Aplica las pendientes **en orden de versión** y registra cada una con su *checksum*.

```text
order-service/src/main/resources/db/migration/
├── V1__crear_tablas.sql
├── V2__triggers.sql
└── V3__pkg_orders.sql
```

## Convención de nombres

```text
V3__pkg_orders.sql
│ │ └─ descripción (los _ se muestran como espacios)
│ └─── DOS guiones bajos
└───── versión (1, 2, 3 o 1.1, 2026.12.08…)
```

| Prefijo | Significado |
|---|---|
| `V` | Versionada: se ejecuta **una sola vez** |
| `R` | Repetible: se re-ejecuta cada vez que su contenido cambia (útil para vistas o paquetes) |
| `U` | *Undo* (solo en la edición de pago) |

## Reglas de oro

1. **Nunca edites una migración ya aplicada.** Flyway guarda su checksum; si cambia, la app no
   arranca: `Validate failed: Migration checksum mismatch for migration version 3`.
   Para cambiar algo, crea `V5__...`.
2. Excepción en desarrollo: si aún estás iterando, `make clean` borra la base y empiezas de cero.
3. Cada migración debe ser **pequeña y con un propósito**.
4. Los datos de referencia (catálogo inicial) también pueden ser migraciones (`V4__datos_iniciales.sql`).

## PL/SQL dentro de Flyway: la barra `/`

En SQL normal el `;` termina la sentencia. Pero un paquete PL/SQL **contiene** `;` dentro. Flyway
reconoce los bloques `CREATE PACKAGE`, `CREATE TRIGGER`, `BEGIN … END;` y espera una `/` sola en
una línea para cerrarlos, igual que SQL*Plus:

```sql
CREATE OR REPLACE TRIGGER trg_orders_touch
BEFORE UPDATE ON orders
FOR EACH ROW
BEGIN
  :NEW.updated_at := SYSTIMESTAMP;
END;
/
```

⚠️ Si olvidas la `/`, Flyway intentará ejecutar el resto del archivo como parte del trigger y el
error será confuso (`PLS-00103: Encountered the symbol "CREATE"`).

## Configuración

No hace falta ninguna: las opciones por defecto bastan. Algunas útiles:

```yaml
spring:
  flyway:
    locations: classpath:db/migration    # por defecto
    baseline-on-migrate: true             # para adoptar un esquema que ya existía sin historia
    clean-disabled: true                  # por defecto: impide borrar todo por accidente
```

Dependencias en Spring Boot 4: `spring-boot-starter-flyway` **y** `flyway-database-oracle` (desde
Flyway 10 el soporte de cada base va en un módulo aparte).

## 🧪 Compruébalo

```bash
curl -s localhost:8081/actuator/flyway | jq '.contexts[].flywayBeans.flyway.migrations[] | {version, description, state}'
```

```sql
-- make sql-orders
SELECT version, description, success, installed_on FROM flyway_schema_history ORDER BY installed_rank;
```

Experimento: crea `V4__indice_status.sql` con `CREATE INDEX ix_orders_status ON orders(status);`,
reinicia el servicio y revisa la tabla de historia. Luego edita `V1` (un espacio basta) y observa
el error de checksum. Deshaz el cambio.

## Para recordar

- 💡 `V<n>__desc.sql`, dos guiones bajos, en `db/migration`.
- 💡 Una migración aplicada no se toca: se crea otra.
- 💡 Bloques PL/SQL terminan con `/` en su propia línea.

---

⬅️ [JPA](05-jpa.md) · ➡️ [RestClient](07-restclient.md)
