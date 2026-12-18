CREATE TABLE stock_movements (
  id               NUMBER(19)   GENERATED ALWAYS AS IDENTITY,
  sku              VARCHAR2(20) NOT NULL,
  delta_available  NUMBER(10)   NOT NULL,
  delta_reserved   NUMBER(10)   NOT NULL,
  moved_at         TIMESTAMP    DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_stock_movements PRIMARY KEY (id)
);

CREATE OR REPLACE TRIGGER trg_stock_movements
  AFTER UPDATE OF available, reserved ON stock
  FOR EACH ROW
BEGIN
  INSERT INTO stock_movements (sku, delta_available, delta_reserved)
  VALUES (:NEW.sku, :NEW.available - :OLD.available, :NEW.reserved - :OLD.reserved);
END;
/
