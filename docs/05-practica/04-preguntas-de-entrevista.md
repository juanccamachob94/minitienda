# Práctica 4 · Preguntas de entrevista

Intenta responder en voz alta **antes** de desplegar la respuesta. Cada respuesta remite al lugar
del proyecto donde se ve el concepto.

## Spring Boot

<details><summary>1. ¿Qué diferencia hay entre Spring Framework y Spring Boot?</summary>

Spring es el contenedor de IoC/DI y sus módulos (MVC, JDBC, transacciones…). Spring Boot
**autoconfigura** Spring según el classpath y las propiedades, trae servidor embebido y starters
con versiones compatibles. → [Spring Boot 1](../04-guia-implementacion/02-spring-boot/01-fundamentos.md)
</details>

<details><summary>2. ¿Por qué inyección por constructor?</summary>

Campos `final` (inmutables), dependencias obligatorias y visibles, la clase se puede instanciar en
pruebas sin Spring (`new OrderService(mock, ...)`), y detecta ciclos al arrancar.
</details>

<details><summary>3. ¿Por qué un `@Transactional` puede no funcionar?</summary>

Funciona por **proxy**: no aplica en llamadas internas (`this.metodo()`), en métodos privados, ni
en objetos que no son beans. Además, por defecto solo revierte con excepciones **no verificadas**.
</details>

<details><summary>4. ¿Por qué en `OrderService.create` la transacción no envuelve la llamada HTTP?</summary>

Una transacción retiene una conexión del pool (5 en total). Esperar la red con la conexión tomada
agota el pool con pocas peticiones lentas. Transacciones cortas: HTTP fuera, PL/SQL dentro.
</details>

<details><summary>5. ¿Qué es el problema N + 1 en JPA y cómo lo resuelves?</summary>

Cargar N entidades y luego una consulta por cada una para su relación LAZY. Se resuelve con
`@EntityGraph`, `JOIN FETCH` o `@BatchSize`. → `OrderRepository`
</details>

<details><summary>6. ¿Por qué no devolver entidades JPA en el controlador?</summary>

Acopla el contrato a la base, provoca `LazyInitializationException` o ciclos al serializar, y
expone campos internos. Se usan DTOs (records). → `OrderResponse.from`
</details>

<details><summary>7. ¿`ddl-auto: update` en producción?</summary>

No. El esquema se versiona con migraciones (Flyway) y Hibernate solo **valida** (`validate`).
</details>

<details><summary>8. ¿Qué aportan los hilos virtuales?</summary>

Hilos baratos gestionados por la JVM: el código bloqueante (RestClient, JDBC) escala a miles de
peticiones concurrentes sin programación reactiva. Ideal para servicios que esperan E/S, como el gateway.
</details>

## PL/SQL y Oracle

<details><summary>9. ¿Cómo evita MiniTienda vender dos veces la última unidad?</summary>

`SELECT ... FOR UPDATE` dentro de `RESERVE_STOCK`: bloquea la fila; el segundo pedido espera y lee
el valor ya confirmado. Respaldo: `CHECK (available >= 0)`. → [PL/SQL 8](../04-guia-implementacion/03-plsql-oracle/08-transacciones-y-bloqueos.md)
</details>

<details><summary>10. ¿Cómo se evitan los deadlocks en la reserva?</summary>

Bloqueando las filas **siempre en el mismo orden** (`ORDER BY sku` en `parse_items`).
</details>

<details><summary>11. Diferencia entre spec y body de un paquete.</summary>

La spec es la interfaz pública (firmas, constantes, tipos públicos); el body, la implementación y
lo privado. Cambiar solo el body no invalida a los dependientes.
</details>

<details><summary>12. ¿Para qué sirve un SAVEPOINT en `RESERVE_STOCK`?</summary>

Deshacer los descuentos parciales cuando una línea no alcanza (todo o nada) **sin** perder la
transacción, para poder registrar el rechazo.
</details>

<details><summary>13. ¿Qué es `BULK COLLECT` y `FORALL` y por qué son más rápidos?</summary>

Operaciones masivas que reducen los cambios de contexto entre el motor PL/SQL y el SQL a uno solo.
En la prueba del curso: 2.15 s vs 0.05 s para 100 000 inserts.
</details>

<details><summary>14. ¿Qué tiene de malo `WHEN OTHERS THEN NULL`?</summary>

Se traga cualquier error: datos inconsistentes y fallos invisibles. `WHEN OTHERS` solo con registro
y `RAISE;`.
</details>

<details><summary>15. ¿Por qué el paquete no hace COMMIT?</summary>

Quien abre la transacción la cierra: así el llamador puede combinar operaciones (pedido + outbox)
de forma atómica o revertirlas.
</details>

<details><summary>16. ¿Cómo devuelves un conjunto de filas desde PL/SQL a Java?</summary>

Con un `SYS_REFCURSOR`; en Spring, `SqlOutParameter(Types.REF_CURSOR, rowMapper)`. → `DAILY_SALES`
</details>

<details><summary>17. ¿Cuándo usar un trigger?</summary>

Auditoría, historial, columnas técnicas (`updated_at`). No para la lógica de negocio central ni
para llamadas externas.
</details>

## Kafka

<details><summary>18. ¿Cómo garantiza Kafka el orden?</summary>

Solo dentro de una partición. Con la misma **clave** (id del pedido), todos los eventos de un
pedido van a la misma partición.
</details>

<details><summary>19. Tienes 3 particiones y 5 consumidores en el mismo grupo. ¿Qué pasa?</summary>

3 consumen (uno por partición) y 2 quedan ociosos. Paralelismo máximo = particiones.
</details>

<details><summary>20. ¿Qué pasa si dos servicios distintos consumen el mismo tópico?</summary>

Si tienen distinto `groupId`, cada uno recibe **todos** los mensajes (fan-out). Con el mismo
`groupId`, se reparten.
</details>

<details><summary>21. "Al menos una vez" vs "exactamente una vez".</summary>

Kafka + commit tras procesar = al menos una vez (duplicados posibles). "Exactamente una vez" en
efecto se consigue con consumidores **idempotentes**. Las transacciones de Kafka solo cubren
Kafka → Kafka.
</details>

<details><summary>22. ¿Qué es el problema de la escritura doble y cómo lo resuelve el outbox?</summary>

Escribir en la base y en Kafka no es atómico. El outbox guarda el evento en la **misma
transacción** que los datos y un relay lo publica después. → [ADR-004](../02-adr/ADR-004-transactional-outbox.md)
</details>

<details><summary>23. Tres formas de hacer idempotente un consumidor.</summary>

Registro de procesados con clave natural (PK de `reservations`), máquina de estados
(`CHANGE_STATUS` devuelve 0), registro de `eventId`.
</details>

<details><summary>24. ¿Qué es una DLT y cuándo NO reintentar?</summary>

Tópico donde van los mensajes que fallaron tras los reintentos, para no bloquear la partición. No
se reintentan errores permanentes (JSON inválido, pedido inexistente).
</details>

<details><summary>25. ¿Para qué sirven los dos listeners (INTERNAL/EXTERNAL) del broker?</summary>

El cliente usa la dirección **anunciada** por el broker. Los contenedores necesitan `kafka:19092`;
el host necesita `localhost:9092`.
</details>

## GraphQL

<details><summary>26. ¿Ventajas de GraphQL sobre REST para un frontend?</summary>

El cliente elige los campos (sin over/under-fetching), una petición combina varias fuentes,
esquema tipado y autodocumentado, suscripciones integradas.
</details>

<details><summary>27. ¿Qué es el N + 1 en GraphQL y cómo se resuelve?</summary>

Un resolver por cada elemento de una lista. Se agrupa con DataLoader; en Spring, `@BatchMapping`.
</details>

<details><summary>28. ¿Por qué GraphQL responde 200 con errores?</summary>

Porque puede haber **datos parciales**: algunos campos se resolvieron y otros no. Los errores van
en `errors` con `path` y `extensions`.
</details>

<details><summary>29. ¿Cómo llega un evento de Kafka al navegador?</summary>

Listener con grupo único por instancia → `Sinks.Many` multicast → `Flux` filtrado en
`@SubscriptionMapping` → WebSocket (`graphql-transport-ws`) → `useSubscription`.
</details>

<details><summary>30. ¿Por qué el grupo del gateway lleva un UUID?</summary>

Cada instancia debe recibir **todos** los eventos para sus propios clientes conectados. Con un
grupo compartido se repartirían.
</details>

## React

<details><summary>31. ¿Por qué no hay que mutar el estado?</summary>

React detecta cambios comparando referencias. Si mutas, la referencia no cambia y no re-renderiza.
</details>

<details><summary>32. ¿Cuándo usar `useEffect`?</summary>

Para sincronizar con sistemas externos (localStorage, temporizadores, suscripciones), con limpieza.
No para derivar datos ni responder a eventos del usuario.
</details>

<details><summary>33. ¿Context o Apollo para guardar los productos?</summary>

Apollo: son datos del servidor (caché, refresco, normalización). Context para estado del cliente
compartido (carrito).
</details>

<details><summary>34. ¿Qué es la caché normalizada y qué ganas con `keyFields`?</summary>

Apollo guarda cada objeto una vez por `__typename` + id. Con `keyFields: ['sku']`, la respuesta de
`restock` actualiza el producto en todas las pantallas sin refetch.
</details>

<details><summary>35. La pantalla queda en PENDING aunque el pedido se confirmó. ¿Por qué?</summary>

El evento llegó antes de abrir la suscripción y la caché servía el resultado de la mutación.
Solución: `cache-and-network` + polling mientras esté PENDING. → [Problemas reales 8](03-problemas-reales.md)
</details>

## Arquitectura

<details><summary>36. ¿Por qué un esquema por servicio y no tablas compartidas?</summary>

Para que cada servicio sea dueño de sus datos y pueda cambiarlos sin romper a otros. La
comunicación es por APIs y eventos.
</details>

<details><summary>37. ¿Cuándo comunicación síncrona y cuándo asíncrona?</summary>

Síncrona cuando necesitas la respuesta para continuar (precios). Asíncrona cuando el llamador no
debe esperar o el destino puede estar caído (reserva, correos).
</details>

<details><summary>38. ¿Qué es la consistencia eventual y cómo se comunica al usuario?</summary>

Los servicios coinciden **tras un tiempo**, no al instante. Se muestra honestamente con estados
intermedios (PENDING) y actualizaciones en vivo.
</details>

<details><summary>39. ¿Qué es una saga?</summary>

Una transacción de negocio distribuida en pasos locales, con **compensaciones** para deshacer
pasos ante un fallo. → [Ejercicio 2](02-ejercicios.md)
</details>

<details><summary>40. Si duplicas order-service, ¿qué se rompe?</summary>

El relay del outbox: ambas instancias publicarían lo mismo. Solución: `FOR UPDATE SKIP LOCKED`,
particionado o CDC. → [Ejercicio 4](02-ejercicios.md)
</details>

---

⬅️ [Problemas reales](03-problemas-reales.md) · ➡️ [Chuletas](05-chuletas.md)
