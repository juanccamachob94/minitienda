CREATE OR REPLACE PACKAGE pkg_inventory AS

  c_invalid_input      CONSTANT PLS_INTEGER := -20101;
  c_product_not_found  CONSTANT PLS_INTEGER := -20102;

  PROCEDURE restock(p_sku IN VARCHAR2, p_quantity IN NUMBER);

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

END pkg_inventory;
/
