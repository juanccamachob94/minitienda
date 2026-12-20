CREATE OR REPLACE PACKAGE pkg_inventory AS

  c_invalid_input      CONSTANT PLS_INTEGER := -20101;
  c_product_not_found  CONSTANT PLS_INTEGER := -20102;

  PROCEDURE restock(p_sku IN VARCHAR2, p_quantity IN NUMBER);

  PROCEDURE reserve_stock(
    p_order_id  IN  NUMBER,
    p_sku       IN  VARCHAR2,
    p_quantity  IN  NUMBER,
    o_status    OUT VARCHAR2,
    o_reason    OUT VARCHAR2
  );

END pkg_inventory;
/

CREATE OR REPLACE PACKAGE BODY pkg_inventory AS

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

  PROCEDURE reserve_stock(
    p_order_id  IN  NUMBER,
    p_sku       IN  VARCHAR2,
    p_quantity  IN  NUMBER,
    o_status    OUT VARCHAR2,
    o_reason    OUT VARCHAR2
  ) IS
    v_available  stock.available%TYPE;
  BEGIN
    IF p_quantity IS NULL OR p_quantity <= 0 THEN
      RAISE_APPLICATION_ERROR(c_invalid_input, 'La cantidad debe ser mayor que 0');
    END IF;

    -- 1. ¿Cuánto hay disponible?
    BEGIN
      SELECT available
        INTO v_available
        FROM stock
        WHERE sku = p_sku;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        v_available := NULL;
    END;

    -- 2. Decidir
    IF v_available IS NULL THEN
      o_status := 'REJECTED';
      o_reason := 'El producto ' || p_sku || ' no existe';
    ELSIF v_available < p_quantity THEN
      o_status := 'REJECTED';
      o_reason := 'Stock insuficiente para ' || p_sku
                  || ': disponible ' || v_available || ', pedido ' || p_quantity;
    ELSE
      UPDATE stock
          SET available  = available - p_quantity,
              reserved   = reserved + p_quantity,
              updated_at = SYSTIMESTAMP
        WHERE sku = p_sku;

      o_status := 'RESERVED';
      o_reason := NULL;
    END IF;

    -- 3. Registrar el resultado (también los rechazos)
    INSERT INTO reservations (order_id, status, reason)
    VALUES (p_order_id, o_status, o_reason);

    IF o_status = 'RESERVED' THEN
      INSERT INTO reservation_lines (order_id, sku, quantity)
      VALUES (p_order_id, p_sku, p_quantity);
    END IF;
  END reserve_stock;

END pkg_inventory;
/
