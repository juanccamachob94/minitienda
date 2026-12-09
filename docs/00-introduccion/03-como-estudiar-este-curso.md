# 03 · Cómo estudiar este curso

## El método: leer → ejecutar → romper → explicar

Aprender rápido no es leer rápido. Para cada concepto:

1. **Leer** la explicación y el porqué.
2. **Ejecutar** el ejemplo (SQL*Plus, `curl`, GraphiQL, el navegador).
3. **Romperlo a propósito**: cambia un valor, quita una anotación, manda un dato inválido.
   Observa el error. Los errores que provocaste tú no te sorprenden en el trabajo.
4. **Explicarlo** en voz alta o por escrito en dos frases. Si no puedes, vuelve al paso 1.

Cada guía termina con una sección **"Compruébalo"** y otra **"Para recordar"**. No te las saltes:
son la parte del paso 3 y 4.

## Dos formas de usar el repositorio

### A) Como proyecto de referencia (plan de 1 día)

El código ya funciona. Lees la guía de cada tecnología con el archivo real abierto al lado y
haces los experimentos. Los archivos tienen comentarios en español que repiten lo esencial.

### B) Construirlo desde cero (plan de 3 días)

```bash
# Copia el proyecto terminado como "solucionario" fuera de tu carpeta de trabajo
cp -R mini-shop ~/minitienda-solucion

# Crea tu carpeta vacía y ve construyendo con la guía
mkdir ~/minitienda && cd ~/minitienda
cp -R ~/minitienda-solucion/docs .        # te llevas el libro
```

Luego sigue [la guía de implementación](../04-guia-implementacion/README.md) en orden. Cuando te
atores, compara con el solucionario (`diff -r` es tu amigo).

## Convenciones de este libro

- 💡 **Idea clave**: lo que tienes que recordar aunque olvides todo lo demás.
- ⚠️ **Cuidado**: un error común o una trampa real (muchas vienen de bugs que aparecieron al
  construir este proyecto; ver [Problemas reales](../05-practica/03-problemas-reales.md)).
- 🧪 **Compruébalo**: un experimento para hacer ahora.
- Los bloques `sql` se ejecutan en SQL*Plus (`make sql-orders` o `make sql-inventory`).
- Los bloques `bash` se ejecutan desde la carpeta indicada; si no se indica, desde `docker-dev/`.
- El código está en inglés (nombres de clases y variables, como en la industria); los
  comentarios y la documentación, en español.

## Glosario mínimo para empezar

| Término | Significado |
|---|---|
| **Microservicio** | Aplicación pequeña, con una responsabilidad, que se despliega por separado y es dueña de sus datos |
| **Síncrono** | Llamo y espero la respuesta (HTTP/REST) |
| **Asíncrono** | Dejo un mensaje y sigo; otro lo procesa cuando pueda (Kafka) |
| **Evento** | Un hecho que ya ocurrió, en pasado: `OrderCreated`, `StockReserved` |
| **Esquema** (Oracle) | El conjunto de objetos (tablas, paquetes...) de un usuario. En Oracle, usuario = esquema |
| **Tópico** (Kafka) | Un "canal" con nombre donde se publican eventos de un tipo |
| **BFF** | *Backend For Frontend*: una API hecha a la medida de una interfaz |
| **Idempotente** | Que hacerlo dos veces da el mismo resultado que hacerlo una vez |
| **Consistencia eventual** | Los datos quedan coherentes "en un momento", no instantáneamente |
| **DTO** | *Data Transfer Object*: objeto que solo transporta datos entre capas o sistemas |

El glosario completo de cada tecnología está en las [chuletas](../05-practica/05-chuletas.md).

---

⬅️ Anterior: [Preparar el entorno](02-preparar-el-entorno.md) · ➡️ Siguiente: [Requerimiento](../01-requerimiento/requerimiento.md)
