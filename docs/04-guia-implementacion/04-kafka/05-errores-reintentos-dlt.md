# Kafka 5 · Errores, reintentos y Dead Letter Topic

## El problema: el mensaje envenenado

Si un listener lanza una excepción y simplemente se reintenta para siempre, ese mensaje **bloquea
su partición**: los que vienen detrás nunca se procesan. Y si se ignora, se **pierde**.

La solución estándar:

```mermaid
flowchart LR
    M[Mensaje] --> L{Listener}
    L -->|OK| C[commit del offset]
    L -->|excepción| R{"¿Reintentable y<br/>quedan intentos?"}
    R -->|sí| W["espera (backoff)"] --> L
    R -->|no| D["Publicar en &lt;tópico&gt;-dlt"] --> C
```

## Paso 1 · `DefaultErrorHandler` + `DeadLetterPublishingRecoverer`

```java
@Bean
DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
    var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
            (record, exception) -> new TopicPartition(record.topic() + "-dlt", record.partition()));
    return new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 3));
}
```

| Pieza | Qué hace |
|---|---|
| `DefaultErrorHandler` | Captura la excepción del listener, decide si reintentar y cuándo |
| `FixedBackOff(1000, 3)` | 3 reintentos con 1 s entre ellos (4 intentos en total) |
| `DeadLetterPublishingRecoverer` | Cuando se agotan los intentos, publica el mensaje original en otro tópico |
| El resolver `(record, ex) -> TopicPartition` | Elige destino: `<tópico>-dlt`, **misma partición** (conserva el agrupamiento por clave) |

Basta con declarar el bean: Spring Boot conecta cualquier `CommonErrorHandler` a la fábrica de
listeners.

¿Por qué un resolver explícito? Para que el nombre del tópico DLT sea **predecible** y coincida
con los que crea `create-topics.sh` (recuerda: la autocreación de tópicos está desactivada).

### Cómo reintenta: en el mismo hilo, bloqueando

El `DefaultErrorHandler` hace un *seek* al mensaje fallido y lo vuelve a entregar tras la espera.
Mientras tanto **esa partición** no avanza. Ventaja: se conserva el orden. Costo: los mensajes de
atrás esperan unos segundos.

(Alternativa: `@RetryableTopic`, que manda el mensaje a tópicos de reintento `-retry-1000`,
`-retry-2000`… y libera la partición. Más rendimiento, pero **se pierde el orden**: inadecuado
cuando `OrderCreated` y `OrderStatusChanged` del mismo pedido deben ir en secuencia.)

## Paso 2 · Backoff exponencial (notification-service)

```java
var backOff = new ExponentialBackOff(1_000L, 2.0);   // 1 s, 2 s, 4 s
backOff.setMaxAttempts(3);
return new DefaultErrorHandler(recoverer, backOff);
```

Cuando el que falla es un **sistema externo** (un servidor de correo), espaciar los intentos le da
tiempo de recuperarse en lugar de bombardearlo.

## Paso 3 · Excepciones que no vale la pena reintentar

```java
var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 3));
handler.addNotRetryableExceptions(OrderNotFoundException.class, InvalidStatusTransitionException.class);
```

| Tipo de fallo | Ejemplo | ¿Reintentar? |
|---|---|---|
| **Transitorio** | Base caída, timeout de red, Kafka no responde | ✅ Sí: puede funcionar en un momento |
| **Permanente** | Pedido inexistente, transición inválida, JSON mal formado | ❌ No: fallará igual siempre |

Por defecto, el `DefaultErrorHandler` ya considera no reintentables los errores de deserialización
y conversión (por ejemplo `ConversionException`, `MessageConversionException`), entre otros.

## Paso 4 · La demostración: correos que rebotan

notification-service simula un fallo para los emails del dominio `rebota.test`:

```java
private void send(String eventId, long orderId, String email, String subject, String body) {
    if (!store.markProcessed(eventId)) {
        log.warn("Evento {} repetido: no se reenvía el correo", eventId);
        return;
    }
    if (email.endsWith("@" + failingDomain)) {
        store.forget(eventId);           // ← si no lo "olvidáramos", el reintento lo vería como duplicado
        throw new EmailBouncedException(email);
    }
    store.save(new Notification(...));
}
```

🧪 **Compruébalo**:

1. En la tienda, cambia tu email a `prueba@rebota.test` y haz un pedido.
2. `make logs notification-service`: verás el error repetido con 1 s, 2 s y 4 s de separación, y
   luego la publicación en la DLT.
3. `make consume TOPIC=shop.orders.created-dlt`: el mensaje original con cabeceras como
   `kafka_dlt-exception-message: El servidor de correo rechazó...` y `kafka_dlt-original-offset`.
4. Mientras tanto, **inventario procesó el pedido sin problema**: otro grupo, otro offset. El fallo
   de un consumidor no afecta a los demás.
5. Kafka UI → Topics → `shop.orders.created-dlt` → Messages → abre el mensaje → *Headers*.

## Paso 5 · ¿Y después? Operar la DLT

Un mensaje en la DLT **requiere atención humana**. Flujo típico:

1. **Alertar**: métrica o monitor sobre el tamaño de la DLT.
2. **Diagnosticar** con las cabeceras (excepción, stack trace, offset original).
3. **Corregir** la causa (bug, dato, sistema externo).
4. **Reprocesar**: republicar el mensaje en el tópico original (herramienta interna, Kafka UI o un
   endpoint de administración). Como los consumidores son idempotentes, es seguro.

Ver [ejercicio 6](../../05-practica/02-ejercicios.md): construir un endpoint de reproceso.

## Para recordar

- 💡 Un mensaje que falla para siempre no debe bloquear la partición: reintentos limitados + DLT.
- 💡 `FixedBackOff` o `ExponentialBackOff`; no reintentes errores permanentes.
- 💡 DLT con nombre predecible y misma partición.
- 💡 Reintentar bloqueando conserva el orden; tópicos de reintento lo pierden.

---

⬅️ [El consumidor](04-consumidor.md) · ➡️ [Garantías, idempotencia y outbox](06-garantias-idempotencia-outbox.md)
