# docker-dev 2 · Oracle 23ai Free en un contenedor

## Paso 1 · El servicio en `compose.yml`

```yaml
oracle:
  image: gvenzl/oracle-free:23-slim-faststart
  restart: unless-stopped
  environment:
    ORACLE_PASSWORD: ${ORACLE_PASSWORD:-oracle}   # contraseña de SYS y SYSTEM
  ports:
    - '${ORACLE_PORT:-1521}:1521'
  volumes:
    - oracle_data:/opt/oracle/oradata
    - ./oracle/initdb:/container-entrypoint-initdb.d:ro
  healthcheck:
    test: ['CMD', 'healthcheck.sh']
    interval: 5s
    timeout: 5s
    retries: 30
    start_period: 30s
    start_interval: 2s
```

### Por qué cada línea

| Línea | Por qué |
|---|---|
| `gvenzl/oracle-free` | Imagen mantenida por Gerald Venzl (Oracle), la estándar para desarrollo. Tiene versión para ARM (Apple Silicon) |
| `23-slim` | Versión 23ai sin componentes opcionales: más pequeña |
| `-faststart` | Trae la base **ya creada** dentro de la imagen: el primer arranque toma segundos en vez de minutos |
| `${ORACLE_PASSWORD:-oracle}` | Sintaxis de Compose: valor del `.env` o, si no existe, `oracle` |
| `oracle_data` | Sin este volumen, cada `docker compose down` borraría tus tablas |
| `/container-entrypoint-initdb.d` | La imagen ejecuta los `.sql` y `.sh` de esta carpeta **solo la primera vez** (con el volumen vacío) |
| `healthcheck.sh` | Script incluido en la imagen que verifica que la base acepta conexiones |

## Paso 2 · Conceptos de Oracle que necesitas para este archivo

- **CDB y PDB**: desde la versión 12c, una instancia Oracle es un **contenedor** (CDB, *Container
  Database*) que aloja una o varias **bases enchufables** (PDB, *Pluggable Database*). La imagen
  Free trae la PDB `FREEPDB1`. **Tus datos van en la PDB**, nunca en la raíz (`CDB$ROOT`).
- **Service name**: te conectas a una PDB por su *service name*: `localhost:1521/FREEPDB1`. En JDBC:
  `jdbc:oracle:thin:@localhost:1521/FREEPDB1` (con `/`, no con `:`; los dos puntos serían un SID,
  que es otra cosa).
- **Usuario = esquema**: en Oracle, al crear un usuario se crea un esquema con su mismo nombre.
  Las tablas que crea `orders` viven en el esquema `ORDERS`.

## Paso 3 · El script de inicialización

Crea `docker-dev/oracle/initdb/01-schemas.sql`:

```sql
-- La imagen puede conectarnos a la raíz (CDB$ROOT). Los usuarios de aplicación
-- viven dentro de la base enchufable FREEPDB1.
ALTER SESSION SET CONTAINER = FREEPDB1;

CREATE USER orders IDENTIFIED BY orders_pwd
  DEFAULT TABLESPACE users
  QUOTA UNLIMITED ON users;

GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
      CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE
   TO orders;

-- (lo mismo para inventory / inventory_pwd)
```

| Instrucción | Explicación |
|---|---|
| `ALTER SESSION SET CONTAINER` | Cambia la sesión de SYS a la PDB. Sin esto, crearías un "usuario común" en la raíz (y Oracle exigiría el prefijo `C##`) |
| `DEFAULT TABLESPACE users` | Dónde se guardan físicamente sus tablas. Un *tablespace* es un contenedor lógico de archivos de datos |
| `QUOTA UNLIMITED ON users` | Sin cuota, el usuario puede crear tablas pero no insertar filas (`ORA-01950`) |
| `CREATE SESSION` | Permiso para conectarse. Sin él: `ORA-01045` |
| `CREATE PROCEDURE` | Cubre procedimientos, funciones **y paquetes** |
| Sin `DBA` ni `RESOURCE` | Mínimo privilegio: solo lo necesario |

## Paso 4 · Probarlo

```bash
cd docker-dev
docker compose up -d --wait oracle
make sql-orders            # abre SQL*Plus como ORDERS
```

```sql
SELECT user, sys_context('USERENV', 'CON_NAME') AS pdb FROM dual;
-- USER    PDB
-- ORDERS  FREEPDB1
```

🧪 **Compruébalo**: intenta leer el esquema del otro servicio. Debe fallar.

```sql
SELECT * FROM inventory.products;
-- ORA-00942: table or view does not exist   ← aislamiento entre servicios
```

## Paso 5 · Reiniciar desde cero

Los scripts de `initdb` solo corren con el volumen **vacío**. Si cambias `01-schemas.sql`:

```bash
make clean     # borra el volumen oracle_data
make infra     # vuelve a crear la base y a correr el script
```

## Para recordar

- 💡 Conéctate a la **PDB** (`FREEPDB1`) por **service name**.
- 💡 Usuario = esquema. Un esquema por microservicio.
- 💡 `initdb` corre una sola vez: cambiarlo implica `make clean`.
- ⚠️ Olvidar la `QUOTA` produce `ORA-01950: no privileges on tablespace` al insertar.

---

⬅️ [Conceptos de Compose](01-conceptos-docker-compose.md) · ➡️ [Kafka en docker-dev](03-kafka.md)
