# Requerimiento · MiniTienda

> **Tipo de documento**: requerimiento de producto (lo que en muchas empresas se llama PRD o
> "historia épica"). Describe **qué** necesita el negocio y **cómo sabremos que está bien**. No dice
> cómo se construye: eso es trabajo de los [ADR](../02-adr/) y del [TDD](../03-tdd/).

| Campo | Valor |
|---|---|
| Producto | MiniTienda |
| Versión del documento | 1.0 |
| Estado | Aprobado |
| Fecha | 2026-12-08 |

---

## 1. Contexto y problema

Una tienda de accesorios de computación vende por internet. Hoy toma pedidos por teléfono y
revisa el stock en una hoja de cálculo. Esto provoca:

- **Sobreventa**: dos vendedores venden la última unidad a dos clientes distintos.
- **Clientes a ciegas**: el cliente no sabe si su pedido se pudo surtir hasta que alguien lo llama.
- **Lentitud**: el vendedor no puede tomar el siguiente pedido mientras revisa el stock.

## 2. Objetivo

Construir una tienda en línea donde el cliente haga su pedido en segundos, el sistema verifique el
stock **sin sobrevender nunca**, y el cliente se entere del resultado **en tiempo real** y por correo.

### Métricas de éxito

| Métrica | Meta |
|---|---|
| Pedidos sobrevendidos | **0** (garantizado por diseño, no por suerte) |
| Tiempo para que el cliente vea su pedido creado | < 1 segundo |
| Tiempo para que el cliente vea el resultado (confirmado/rechazado) | < 3 segundos en condiciones normales |
| Correos duplicados por un mismo hecho | 0 |

## 3. Actores

| Actor | Descripción |
|---|---|
| **Cliente** | Persona que compra. Se identifica con su email (no hay login en esta versión) |
| **Administrador** | Empleado que reabastece productos y consulta las ventas |
| **Sistema de correo** | Servicio externo (simulado) que entrega los emails. Puede fallar |

## 4. Historias de usuario

Cada historia tiene **criterios de aceptación** en formato *Dado / Cuando / Entonces* (Gherkin).
Son la definición de "terminado": si todos se cumplen, la historia está lista.

### HU-01 · Ver el catálogo

> **Como** cliente **quiero** ver los productos con su precio y disponibilidad **para** decidir qué comprar.

- **Dado** que existen productos, **cuando** abro la tienda, **entonces** veo nombre, descripción,
  precio y unidades disponibles de cada uno, agrupados por categoría.
- **Dado** un producto con 0 unidades, **entonces** se muestra como "Agotado" y no se puede agregar.
- **Dado** un producto con menos de 5 unidades, **entonces** se muestra como "Últimas unidades".

### HU-02 · Armar un carrito

> **Como** cliente **quiero** juntar varios productos antes de comprar **para** hacer un solo pedido.

- **Cuando** agrego un producto, **entonces** aparece en el carrito con cantidad 1; si ya estaba, su cantidad sube en 1.
- **Cuando** cambio una cantidad a 0 o pulso "Quitar", **entonces** la línea desaparece.
- **Dado** que recargo la página, **entonces** el carrito conserva su contenido.
- **Entonces** veo el total estimado; el precio final lo determina el servidor.

### HU-03 · Hacer un pedido

> **Como** cliente **quiero** confirmar mi carrito **para** comprar los productos.

- **Cuando** confirmo, **entonces** se crea un pedido en estado **PENDING** y lo veo de inmediato
  (sin esperar la verificación de stock).
- **Entonces** el precio de cada línea es el del catálogo **en ese momento**, aunque el navegador
  envíe otro.
- **Dado** un SKU inexistente, **cuando** confirmo, **entonces** veo un error claro y no se crea nada.
- **Dado** una cantidad menor a 1 o mayor a 100, o un email inválido, **entonces** veo un error de validación.
- **Dado** el mismo SKU repetido en dos líneas, **entonces** el pedido se rechaza como inválido.

### HU-04 · Verificar stock sin sobreventa

> **Como** negocio **quiero** que cada pedido se confirme solo si hay stock para TODAS sus líneas
> **para** no prometer lo que no tengo.

- **Dado** stock suficiente para todas las líneas, **entonces** se descuentan las unidades y el pedido pasa a **CONFIRMED**.
- **Dado** que una sola línea no alcanza, **entonces** no se descuenta **nada** (todo o nada) y el
  pedido pasa a **REJECTED** con un motivo legible (p. ej. *"Stock insuficiente para MON-32:
  pedidos 3, disponibles 2"*).
- **Dado** dos pedidos simultáneos por la última unidad, **entonces** exactamente uno se confirma
  y el otro se rechaza.
- **Dado** que el aviso de "pedido creado" llega dos veces al inventario, **entonces** el stock se
  descuenta **una sola vez**.

### HU-05 · Ver el estado en tiempo real

> **Como** cliente **quiero** ver cómo cambia el estado de mi pedido sin recargar **para** saber en qué va.

- **Dado** que estoy viendo un pedido PENDING, **cuando** se confirma o rechaza, **entonces** la
  pantalla se actualiza sola en menos de 3 segundos.
- **Entonces** veo los eventos recibidos y, si fue rechazado, el motivo.

### HU-06 · Consultar mis pedidos

> **Como** cliente **quiero** ver mi historial **para** revisar compras anteriores.

- **Entonces** veo mis pedidos del más reciente al más antiguo, con fecha, productos, total y estado.
- **Entonces** cada línea muestra el precio que pagué, aunque el precio del catálogo haya cambiado después.

### HU-07 · Recibir correos

> **Como** cliente **quiero** recibir un correo al crear mi pedido y otro con su resultado **para** tener constancia.

- **Cuando** se crea el pedido, **entonces** recibo "Recibimos tu pedido #N".
- **Cuando** se confirma, recibo "¡Tu pedido #N está confirmado!"; cuando se rechaza, "No pudimos completar tu pedido #N" con el motivo.
- **Dado** que el sistema de correo falla, **entonces** se reintenta; si sigue fallando, el aviso
  queda guardado para revisión manual y **los demás correos no se detienen**.
- **Dado** que el mismo hecho llega dos veces, **entonces** no recibo dos correos.

### HU-08 · Reabastecer (administrador)

> **Como** administrador **quiero** sumar unidades a un producto **para** volver a venderlo.

- **Cuando** sumo N unidades (1 a 10 000), **entonces** el disponible aumenta en N y se registra el movimiento.
- **Dado** un SKU inexistente o una cantidad ≤ 0, **entonces** veo un error.

### HU-09 · Ver ventas por día (administrador)

> **Como** administrador **quiero** ver cuántos pedidos confirmados y cuánto dinero hubo por día **para** seguir el negocio.

- **Entonces** veo, para los últimos 7 días, la fecha, el número de pedidos **confirmados** y el ingreso.

### HU-10 · Ver la actividad en vivo (administrador)

- **Entonces** veo un listado que se actualiza solo con cada cambio de estado de **cualquier** pedido.

## 5. Requisitos no funcionales

| ID | Requisito |
|---|---|
| RNF-01 | **Integridad**: el stock nunca puede quedar negativo, ni aunque falle el código de aplicación (restricción en base de datos). |
| RNF-02 | **Atomicidad**: un pedido se guarda completo (cabecera, líneas y su aviso) o no se guarda. |
| RNF-03 | **Entrega garantizada**: ningún pedido creado puede quedarse sin ser verificado por inventario, aunque Kafka esté caído al crearlo. |
| RNF-04 | **Idempotencia**: procesar el mismo evento dos veces no debe tener efectos duplicados. |
| RNF-05 | **Aislamiento de fallos**: un mensaje que no se puede procesar no debe bloquear a los siguientes. |
| RNF-06 | **Trazabilidad**: debe quedar historial de cambios de estado de cada pedido y de cada movimiento de stock. |
| RNF-07 | **Desacoplamiento**: cada servicio es dueño de sus datos; ninguno lee las tablas de otro. |
| RNF-08 | **Reproducibilidad**: un desarrollador nuevo levanta todo con un comando. |
| RNF-09 | **Seguridad básica**: el precio lo decide el servidor; la API solo acepta WebSockets del origen del frontend. |

## 6. Fuera de alcance (versión 1)

- Login, roles y autenticación (el email se escribe a mano).
- Pagos, envíos y facturación.
- Cancelación de pedidos por parte del cliente (queda como [ejercicio](../05-practica/02-ejercicios.md)).
- Alta disponibilidad (varias instancias de cada servicio). El diseño lo permite, pero no se configura.

## 7. Datos iniciales

| SKU | Producto | Precio | Stock inicial | Para qué sirve en las pruebas |
|---|---|---|---|---|
| KB-001 | Teclado mecánico | 1 299 | 50 | Compra normal |
| MS-001 | Mouse inalámbrico | 649 | 80 | Compra normal |
| PAD-001 | Mousepad XL | 299 | 100 | Compra normal (prueba de humo) |
| MON-27 | Monitor 27" QHD | 5 499 | 10 | — |
| MON-32 | Monitor 32" 4K | 8 999 | **2** | Concurrencia y "últimas unidades" |
| HS-001 | Audífonos con micro | 1 799 | 25 | — |
| SPK-001 | Bocinas 2.1 | 1 499 | 15 | — |
| SSD-1TB | SSD NVMe 1 TB | 1 899 | 40 | — |
| HDD-4TB | Disco duro 4 TB | 2 299 | 20 | — |
| LTD-001 | Teclado edición limitada | 3 999 | **0** | Pedido rechazado |

## 8. Glosario del negocio

| Término | Definición |
|---|---|
| **SKU** | *Stock Keeping Unit*: código único de un producto |
| **Disponible** | Unidades que se pueden vender ahora |
| **Reservado** | Unidades apartadas para pedidos confirmados (aún no enviadas) |
| **Pedido PENDING** | Creado, esperando verificación de stock |
| **Pedido CONFIRMED** | Stock reservado con éxito |
| **Pedido REJECTED** | No había stock suficiente para alguna línea |

---

➡️ Siguiente: [ADR: las decisiones de arquitectura](../02-adr/README.md)
