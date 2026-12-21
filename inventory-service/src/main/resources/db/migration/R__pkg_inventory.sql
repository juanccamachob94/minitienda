CREATE OR REPLACE PACKAGE pkg_inventory AS

  c_invalid_input      CONSTANT PLS_INTEGER := -20101;
  c_product_not_found  CONSTANT PLS_INTEGER := -20102;

  PROCEDURE restock(p_sku IN VARCHAR2, p_quantity IN NUMBER);

  -- p_items_json: [{"sku":"KB-001","quantity":2}, ...]
  -- o_replayed: 1 si el pedido ya estaba registrado (no se volvió a reservar)
  PROCEDURE reserve_stock(
    p_order_id    IN  NUMBER,
    p_items_json  IN  CLOB,
    o_status      OUT VARCHAR2,
    o_reason      OUT VARCHAR2,
    o_replayed    OUT NUMBER
  );

END pkg_inventory;
/

CREATE OR REPLACE PACKAGE BODY pkg_inventory AS

  -- Tipos privados: solo existen dentro del body
  TYPE t_line  IS RECORD (sku stock.sku%TYPE, quantity NUMBER);
  TYPE t_lines IS TABLE OF t_line;

  PROCEDURE restock(p_sku IN VARCHAR2, p_quantity IN NUMBER) IS
  BEGIN
    IF p_quantity IS NULL OR p_quantity <= 0 THEN
      RAISE_APPLICATION_ERROR(c_invalid_input, 'La cantidad debe ser mayor que 0');
    END IF;

    UPDATE stock
       SET available  = available + p_quantity,
           updated_at = SYSTIMESTAMP
     WHERE sku = p_sku;

    IF SQL%ROWCOUNT = 0 THEN
      RAISE_APPLICATION_ERROR(c_product_not_found, 'El producto ' || p_sku || ' no existe');
    END IF;
  END restock;

  -- JSON -> colección. Junta SKU repetidos y ordena por SKU.
  FUNCTION parse_items(p_items_json IN CLOB) RETURN t_lines IS
    l_lines  t_lines;
  BEGIN
    SELECT jt.sku, SUM(jt.quantity)
      BULK COLLECT INTO l_lines
      FROM JSON_TABLE(p_items_json, '$[*]'
             COLUMNS (sku       VARCHAR2(20) PATH '$.sku',
                      quantity  NUMBER       PATH '$.quantity')) jt
     GROUP BY jt.sku
     ORDER BY jt.sku;

    RETURN l_lines;
  END parse_items;

  -- ¿Ya existe una reserva para este pedido? Si sí, devuelve su resultado.
  FUNCTION find_reservation(
    p_order_id  IN  NUMBER,
    o_status    OUT VARCHAR2,
    o_reason    OUT VARCHAR2
  ) RETURN BOOLEAN IS
  BEGIN
    SELECT status, reason
      INTO o_status, o_reason
      FROM reservations
     WHERE order_id = p_order_id;

    RETURN TRUE;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RETURN FALSE;
  END find_reservation;

  PROCEDURE reserve_stock(
    p_order_id    IN  NUMBER,
    p_items_json  IN  CLOB,
    o_status      OUT VARCHAR2,
    o_reason      OUT VARCHAR2,
    o_replayed    OUT NUMBER
  ) IS
    l_lines      t_lines;
    l_available  stock.available%TYPE;
    e_reject     EXCEPTION;
  BEGIN
    SAVEPOINT sp_before_reserve;   -- SIEMPRE la primera instrucción

    -- 0. Idempotencia: el mismo pedido otra vez devuelve el resultado original
    IF find_reservation(p_order_id, o_status, o_reason) THEN
      o_replayed := 1;
      RETURN;
    END IF;
    o_replayed := 0;

    -- 1. Validar la entrada (antes de tocar nada)
    l_lines := parse_items(p_items_json);

    IF l_lines.COUNT = 0 THEN
      RAISE_APPLICATION_ERROR(c_invalid_input, 'El pedido no tiene líneas');
    END IF;

    FOR i IN 1 .. l_lines.COUNT LOOP
      IF l_lines(i).sku IS NULL OR l_lines(i).quantity IS NULL OR l_lines(i).quantity <= 0 THEN
        RAISE_APPLICATION_ERROR(c_invalid_input, 'Cada línea necesita sku y una cantidad mayor que 0');
      END IF;
    END LOOP;

    -- 2. Decidir: bloquear y comprobar TODAS las líneas, y descontar si alcanzan
    BEGIN
      FOR i IN 1 .. l_lines.COUNT LOOP          -- ordenadas por SKU: evita deadlocks
        BEGIN
          SELECT available
            INTO l_available
            FROM stock
           WHERE sku = l_lines(i).sku
             FOR UPDATE;                         -- bloquea la fila hasta COMMIT/ROLLBACK
        EXCEPTION
          WHEN NO_DATA_FOUND THEN
            o_reason := 'El producto ' || l_lines(i).sku || ' no existe';
            RAISE e_reject;
        END;

        IF l_available < l_lines(i).quantity THEN
          o_reason := 'Stock insuficiente para ' || l_lines(i).sku
                      || ': disponible ' || l_available || ', pedido ' || l_lines(i).quantity;
          RAISE e_reject;
        END IF;
      END LOOP;

      FORALL i IN 1 .. l_lines.COUNT
        UPDATE stock
           SET available  = available - l_lines(i).quantity,
               reserved   = reserved + l_lines(i).quantity,
               updated_at = SYSTIMESTAMP
         WHERE sku = l_lines(i).sku;

      o_status := 'RESERVED';
      o_reason := NULL;
    EXCEPTION
      WHEN e_reject THEN
        ROLLBACK TO sp_before_reserve;           -- también libera los bloqueos
        o_status := 'REJECTED';
    END;

    -- 3. Registrar el resultado (una sola vez, sea RESERVED o REJECTED)
    INSERT INTO reservations (order_id, status, reason)
    VALUES (p_order_id, o_status, o_reason);

    IF o_status = 'RESERVED' THEN
      FORALL i IN 1 .. l_lines.COUNT
        INSERT INTO reservation_lines (order_id, sku, quantity)
        VALUES (p_order_id, l_lines(i).sku, l_lines(i).quantity);
    END IF;

  EXCEPTION
    WHEN DUP_VAL_ON_INDEX THEN
      -- Carrera: otra sesión registró este mismo pedido mientras trabajábamos
      ROLLBACK TO sp_before_reserve;
      IF NOT find_reservation(p_order_id, o_status, o_reason) THEN
        RAISE;
      END IF;
      o_replayed := 1;
    WHEN OTHERS THEN
      ROLLBACK TO sp_before_reserve;
      RAISE;
  END reserve_stock;

END pkg_inventory;
/
