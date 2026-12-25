CREATE OR REPLACE PACKAGE pkg_orders AS
  -- Estados del pedido
  c_pending    CONSTANT VARCHAR2(10) := 'PENDING';
  c_confirmed  CONSTANT VARCHAR2(10) := 'CONFIRMED';
  c_rejected   CONSTANT VARCHAR2(10) := 'REJECTED';

  -- Tópicos donde se publican los eventos del outbox
  c_topic_order_created   CONSTANT VARCHAR2(100) := 'shop.orders.created';
  c_topic_status_changed  CONSTANT VARCHAR2(100) := 'shop.orders.status-changed';

  -- Errores de negocio
  c_invalid_order       CONSTANT PLS_INTEGER := -20001;
  c_order_not_found     CONSTANT PLS_INTEGER := -20002;
  c_invalid_transition  CONSTANT PLS_INTEGER := -20003;

  -- Crea el pedido con sus líneas y encola OrderCreated. Devuelve el id.
  -- p_items_json: [{"sku":"KB-001","quantity":2,"unitPrice":1299}, ...]
  FUNCTION create_order(
    p_customer_email  IN VARCHAR2,
    p_items_json      IN CLOB
  ) RETURN NUMBER;

  -- Cambia el estado y encola OrderStatusChanged.
  -- Devuelve 1 si cambió y 0 si ya estaba en ese estado (idempotente).
  FUNCTION change_status(
    p_order_id    IN NUMBER,
    p_new_status  IN VARCHAR2,
    p_reason      IN VARCHAR2 DEFAULT NULL
  ) RETURN NUMBER;

  -- Ventas por día (solo pedidos CONFIRMED) de los últimos p_days días, hoy incluido.
  -- Devuelve un cursor con las columnas day (YYYY-MM-DD), orders y revenue.
  FUNCTION daily_sales(p_days IN NUMBER DEFAULT 7) RETURN SYS_REFCURSOR;
END pkg_orders;
/

CREATE OR REPLACE PACKAGE BODY pkg_orders AS

  -- ---------- Privadas ----------

  FUNCTION now_iso RETURN VARCHAR2 IS
  BEGIN
    RETURN TO_CHAR(SYS_EXTRACT_UTC(SYSTIMESTAMP), 'YYYY-MM-DD"T"HH24:MI:SS.FF3"Z"');
  END now_iso;

  FUNCTION new_event_id RETURN VARCHAR2 IS
  BEGIN
    RETURN LOWER(RAWTOHEX(SYS_GUID()));
  END new_event_id;

  PROCEDURE enqueue(
    p_aggregate_id  IN NUMBER,
    p_event_type    IN VARCHAR2,
    p_topic         IN VARCHAR2,
    p_payload       IN CLOB
  ) IS
  BEGIN
    INSERT INTO outbox (aggregate_id, event_type, topic, payload)
    VALUES (p_aggregate_id, p_event_type, p_topic, p_payload);
  END enqueue;

  FUNCTION order_created_payload(p_order_id IN NUMBER) RETURN CLOB IS
    -- Las funciones privadas no se pueden llamar dentro de SQL: se evalúan antes
    l_event_id     VARCHAR2(32)  := new_event_id();
    l_occurred_at  VARCHAR2(30)  := now_iso();
    l_payload      CLOB;
  BEGIN
    SELECT JSON_OBJECT(
             'eventId'       VALUE l_event_id,
             'eventType'     VALUE 'OrderCreated',
             'occurredAt'    VALUE l_occurred_at,
             'orderId'       VALUE o.id,
             'customerEmail' VALUE o.customer_email,
             'total'         VALUE o.total,
             'items'         VALUE (
               SELECT JSON_ARRAYAGG(
                        JSON_OBJECT(
                          'sku'       VALUE i.sku,
                          'quantity'  VALUE i.quantity,
                          'unitPrice' VALUE i.unit_price
                        )
                        ORDER BY i.sku
                        RETURNING CLOB
                      )
                 FROM order_items i
                WHERE i.order_id = o.id
             )
             RETURNING CLOB
           )
      INTO l_payload
      FROM orders o
     WHERE o.id = p_order_id;

    RETURN l_payload;
  END order_created_payload;

  -- ---------- Públicas ----------

  FUNCTION create_order(
    p_customer_email  IN VARCHAR2,
    p_items_json      IN CLOB
  ) RETURN NUMBER IS
    l_email     orders.customer_email%TYPE;
    l_order_id  orders.id%TYPE;
    l_total     orders.total%TYPE;
    l_lines     PLS_INTEGER;
    l_invalid   PLS_INTEGER;
  BEGIN
    SAVEPOINT sp_create_order;

    l_email := LOWER(TRIM(p_customer_email));
    IF l_email IS NULL OR l_email NOT LIKE '_%@_%._%' THEN
      RAISE_APPLICATION_ERROR(c_invalid_order, 'El email del cliente no es válido');
    END IF;

    -- Un solo recorrido del JSON para validar y calcular el total
    SELECT COUNT(*),
           SUM(quantity * unit_price),
           COUNT(CASE WHEN sku IS NULL OR quantity IS NULL OR quantity <= 0
                        OR unit_price IS NULL OR unit_price <= 0 THEN 1 END)
      INTO l_lines, l_total, l_invalid
      FROM JSON_TABLE(p_items_json, '$[*]'
             COLUMNS (
               sku         VARCHAR2(20) PATH '$.sku',
               quantity    NUMBER       PATH '$.quantity',
               unit_price  NUMBER       PATH '$.unitPrice'
             ));

    IF l_lines = 0 THEN
      RAISE_APPLICATION_ERROR(c_invalid_order, 'El pedido no tiene líneas');
    END IF;
    IF l_invalid > 0 THEN
      RAISE_APPLICATION_ERROR(c_invalid_order, 'Cada línea necesita sku, cantidad y precio mayores que 0');
    END IF;

    INSERT INTO orders (customer_email, status, total)
    VALUES (l_email, c_pending, l_total)
    RETURNING id INTO l_order_id;

    INSERT INTO order_items (order_id, sku, quantity, unit_price)
    SELECT l_order_id, sku, quantity, unit_price
      FROM JSON_TABLE(p_items_json, '$[*]'
             COLUMNS (
               sku         VARCHAR2(20) PATH '$.sku',
               quantity    NUMBER       PATH '$.quantity',
               unit_price  NUMBER       PATH '$.unitPrice'
             ));

    enqueue(l_order_id, 'OrderCreated', c_topic_order_created, order_created_payload(l_order_id));

    RETURN l_order_id;
  EXCEPTION
    WHEN DUP_VAL_ON_INDEX THEN
      ROLLBACK TO sp_create_order;
      RAISE_APPLICATION_ERROR(c_invalid_order, 'El pedido repite un SKU');
    WHEN OTHERS THEN
      ROLLBACK TO sp_create_order;
      RAISE;
  END create_order;

  FUNCTION change_status(
    p_order_id    IN NUMBER,
    p_new_status  IN VARCHAR2,
    p_reason      IN VARCHAR2 DEFAULT NULL
  ) RETURN NUMBER IS
    l_old_status  orders.status%TYPE;
    l_email       orders.customer_email%TYPE;
    l_total       orders.total%TYPE;
    l_event_id    VARCHAR2(32);
    l_occurred_at VARCHAR2(30);
    l_payload     CLOB;
  BEGIN
    SAVEPOINT sp_change_status;

    BEGIN
      SELECT status, customer_email, total
        INTO l_old_status, l_email, l_total
        FROM orders
       WHERE id = p_order_id
         FOR UPDATE;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(c_order_not_found, 'El pedido ' || p_order_id || ' no existe');
    END;

    -- Mismo estado: el evento llegó repetido, no hay nada que hacer
    IF l_old_status = p_new_status THEN
      RETURN 0;
    END IF;

    -- Única transición válida: PENDING -> CONFIRMED | REJECTED
    IF l_old_status <> c_pending OR p_new_status NOT IN (c_confirmed, c_rejected) THEN
      RAISE_APPLICATION_ERROR(c_invalid_transition,
        'El pedido ' || p_order_id || ' no puede pasar de ' || l_old_status || ' a ' || p_new_status);
    END IF;

    UPDATE orders
       SET status = p_new_status,
           status_reason = p_reason
     WHERE id = p_order_id;

    l_event_id := new_event_id();
    l_occurred_at := now_iso();

    SELECT JSON_OBJECT(
             'eventId'        VALUE l_event_id,
             'eventType'      VALUE 'OrderStatusChanged',
             'occurredAt'     VALUE l_occurred_at,
             'orderId'        VALUE p_order_id,
             'customerEmail'  VALUE l_email,
             'previousStatus' VALUE l_old_status,
             'status'         VALUE p_new_status,
             'reason'         VALUE p_reason,
             'total'          VALUE l_total
             RETURNING CLOB
           )
      INTO l_payload
      FROM dual;

    enqueue(p_order_id, 'OrderStatusChanged', c_topic_status_changed, l_payload);

    RETURN 1;
  EXCEPTION
    WHEN OTHERS THEN
      ROLLBACK TO sp_change_status;
      RAISE;
  END change_status;

  FUNCTION daily_sales(p_days IN NUMBER DEFAULT 7) RETURN SYS_REFCURSOR IS
    l_cursor  SYS_REFCURSOR;
  BEGIN
    OPEN l_cursor FOR
      SELECT TO_CHAR(TRUNC(created_at), 'YYYY-MM-DD') AS day,
             COUNT(*)                                 AS orders,
             SUM(total)                               AS revenue
        FROM orders
       WHERE status = c_confirmed
         AND created_at >= TRUNC(SYSDATE) - (NVL(p_days, 7) - 1)
       GROUP BY TRUNC(created_at)
       ORDER BY TRUNC(created_at);
    RETURN l_cursor;  -- quien llama lo recorre y lo cierra
  END daily_sales;

END pkg_orders;
/
