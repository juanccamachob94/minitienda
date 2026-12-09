# Práctica 3 · Problemas reales y cómo se resolvieron

Estos problemas **ocurrieron de verdad** mientras se construía MiniTienda. Se documentan porque
depurarlos enseña más que cualquier ejemplo perfecto. Formato: síntoma → causa → solución → lección.

---

## 1. Un 404 que salía como 500 (cadena de causas de Oracle)

**Síntoma**: `POST /api/products/NOPE/restock` respondía **500** en vez de 404, aunque el
`ApiExceptionHandler` buscaba el código `20102`.

**Causa**: el handler usaba `ex.getMostSpecificCause()` esperando una `SQLException`. Con ojdbc, la
causa más profunda es una `oracle.jdbc.OracleDatabaseException` interna, que **no** es
`SQLException`. El `instanceof` fallaba y caía en el manejo genérico.

**Solución**: recorrer la cadena de causas y quedarse con la **primera** `SQLException`:

```java
for (Throwable t = ex; t != null; t = t.getCause()) {
    if (t instanceof SQLException sql) return Optional.of(sql);
}
```

**Lección**: no asumas la forma de la cadena de excepciones de una librería. Escribe una prueba
(`ApiExceptionHandlerTest`) que la reproduzca.

---

## 2. `PLS-00231`: función privada usada en SQL

**Síntoma**: Flyway falló al compilar `PKG_ORDERS`:
`PLS-00231: function 'NEW_EVENT_ID' may not be used in SQL`.

**Causa**: `new_event_id()` y `now_iso()` eran privadas (solo en el body) y se llamaban **dentro**
de un `SELECT JSON_OBJECT(...)`. El motor SQL solo ve funciones públicas.

**Solución**: asignarlas primero a variables locales y usar las variables en el SQL.

**Lección**: PL/SQL y SQL son **dos motores**; lo privado del paquete solo existe para el motor PL/SQL.

---

## 3. `PLS-00684`: `RETURNING CLOB` en una asignación

**Síntoma**: `l_payload := JSON_OBJECT(... RETURNING CLOB);` no compilaba.

**Causa**: las funciones SQL/JSON con `RETURNING CLOB` solo están disponibles dentro de sentencias SQL.

**Solución**: `SELECT JSON_OBJECT(... RETURNING CLOB) INTO l_payload FROM dual;`

**Lección**: cuando una función "de SQL" se resiste en PL/SQL, envuélvela en un `SELECT ... FROM dual`.

---

## 4. Un email válido rechazado por un espacio

**Síntoma**: `" ana@test.com"` (con espacio inicial, pegado desde otro lado) era rechazado por el
`REGEXP_LIKE` del paquete.

**Solución**: normalizar **antes** de validar: `l_email := LOWER(TRIM(p_customer_email))`.

**Lección**: normaliza la entrada en un solo lugar y valida el valor normalizado. Así además
`Ana@Test.com` y `ana@test.com` son el mismo cliente.

---

## 5. Pedidos a medias tras un error (el SAVEPOINT que faltaba)

**Síntoma**: probando en SQL*Plus, un `create_order` con un SKU repetido lanzaba el error… pero el
pedido y sus primeras líneas **seguían ahí**, y un `COMMIT` posterior los guardaba.

**Causa**: Oracle revierte la **sentencia** que falló, no el trabajo previo del subprograma. Quien
atrapara la excepción y confirmara, guardaría basura.

**Solución**: `SAVEPOINT sp_create_order` al inicio y `ROLLBACK TO sp_create_order` en cada
manejador antes de propagar.

**Lección**: un subprograma debe dejar la base como estaba si falla, **sin depender** de que el
llamador haga rollback. (Spring lo habría hecho, pero el paquete no debe asumirlo.)

---

## 6. `ORA-18716` al leer fechas con Hibernate 7

**Síntoma**: order-service arrancaba, creaba el pedido con PL/SQL y fallaba **al leerlo** con JPA, con el error
`ORA-18716`.

**Causa**: Hibernate 7 mapea `Instant` a `TIMESTAMP WITH TIME ZONE` por defecto. Las columnas son
`TIMESTAMP` simple y el driver no podía interpretar el valor como instante.

**Solución**:

```yaml
spring.jpa.properties.hibernate:
  type.preferred_instant_jdbc_type: TIMESTAMP
  jdbc.time_zone: UTC
```

**Lección**: al subir de versión mayor (Hibernate 6 → 7), revisa los cambios en el mapeo de
tipos temporales. Y guarda las horas en UTC.

---

## 7. "Invalid request content." (errores de validación inútiles)

**Síntoma**: un pedido con cantidad 0 devolvía `400` con `detail: "Invalid request content."`.
El usuario no sabía qué corregir.

**Solución**: sobrescribir `handleMethodArgumentNotValid` para listar `campo: mensaje`, y fijar
el idioma con `spring.web.locale: es` + `locale-resolver: fixed`:
`items[0].quantity: debe ser mayor que 0`.

**Lección**: los mensajes por defecto son seguros pero genéricos. Un buen API dice **qué** campo falló.

---

## 8. La pantalla se quedaba en "Pendiente" para siempre

**Síntoma**: tras confirmar el pedido, el detalle mostraba PENDING indefinidamente, aunque en la
base estaba CONFIRMED.

**Causa** (dos a la vez):

1. **Carrera**: inventario confirmaba en ~1 s, **antes** de que la página abriera la suscripción.
   El evento se emitió a cero suscriptores.
2. **Caché**: `useQuery(ORDER)` con `cache-first` encontraba el pedido en caché (lo había devuelto
   la mutación, con PENDING) y no consultaba al servidor.

**Solución**: `fetchPolicy: 'cache-and-network'` + polling cada 3 s **solo** mientras esté PENDING.

**Lección**: una suscripción solo ve el futuro. Siempre: estado actual + cambios + reconciliación.

---

## 9. El WebSocket funcionaba en las pruebas pero no en el navegador (403)

**Síntoma**: la suscripción funcionaba probándola con un script de Node, pero en la tienda el
panel "En vivo" nunca recibía nada. En *Network* → WS: **403**.

**Causa**: el navegador envía la cabecera `Origin: http://localhost:5173` en el *handshake*. Spring
rechaza orígenes distintos del propio servidor salvo que estén permitidos. Node no envía `Origin`,
por eso "funcionaba".

**Solución**: `spring.graphql.cors.allowed-origins: http://localhost:5173`. Verificado: `101` con
el origen permitido, `403` con `http://evil.example`.

**Lección**: prueba en el cliente real. Y es una protección de seguridad, no un estorbo: impide que
otra web abra WebSockets con las cookies de tus usuarios.

---

## 10. Aviso "schema inspection": `int` para un argumento nullable

**Síntoma**: al arrancar, el gateway registraba un aviso de *GraphQL schema inspection* sobre
`dailySales`.

**Causa**: el esquema declara `days: Int = 7` (nullable) y el método recibía `int`. Un cliente que
enviara `days: null` provocaría un error.

**Solución**: `@Argument Integer days` y `days != null ? days : 7`.

**Lección**: lee los avisos de arranque; la inspección de esquema compara SDL y Java por ti.

---

## 11. `make up` terminaba antes de que las apps estuvieran listas

**Síntoma**: `make up && make smoke` fallaba a veces: el gateway aún no respondía.

**Solución**: `docker compose up -d --wait` en `apps` y `restart`: espera a los healthchecks.

**Lección**: "el contenedor arrancó" ≠ "el servicio está listo". Healthchecks + `--wait` (o
`depends_on: condition: service_healthy`).

---

## 12. Ruido que **no** es un problema

| Mensaje | Por qué es normal |
|---|---|
| `NOT_COORDINATOR` / `COORDINATOR_NOT_AVAILABLE` en el primer arranque | El coordinador de grupos de Kafka aún se está inicializando; el cliente reintenta solo |
| Ids de pedido con saltos (1, 2, 21…) | IDENTITY usa caché de valores y los rollbacks consumen números |
| Aviso de Kafka sobre `.` y `_` en nombres de tópicos | Solo importa si mezclas ambos caracteres en nombres parecidos |
| Logs duplicados en la consola del navegador | StrictMode ejecuta dos veces en desarrollo |
| Un `AsyncRequestTimeoutException` aislado justo tras reiniciar el gateway | Petición en curso durante el reinicio; no se reprodujo después |

---

## Método de depuración que funcionó

1. **Reproducir** con el mínimo: `curl`, SQL*Plus o GraphiQL, sin la UI.
2. **Seguir el viaje**: `make logs` de todos los servicios implicados y buscar el id del pedido.
3. **Mirar el estado** en cada sistema: tablas (`outbox`, `reservations`), Kafka UI (lag, DLT).
4. **Aislar la capa**: ¿falla PL/SQL en SQL*Plus? ¿El servicio con curl? ¿El gateway en GraphiQL?
5. **Escribir la prueba** que lo reproduce antes de corregir.

---

⬅️ [Ejercicios](02-ejercicios.md) · ➡️ [Preguntas de entrevista](04-preguntas-de-entrevista.md)
