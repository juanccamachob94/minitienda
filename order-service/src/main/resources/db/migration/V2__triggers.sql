-- Mantiene updated_at en cada UPDATE
CREATE OR REPLACE TRIGGER trg_orders_touch
  BEFORE UPDATE ON orders
  FOR EACH ROW
BEGIN
  :NEW.updated_at := SYSTIMESTAMP;
END;
/

-- Registra cada estado nuevo: el inicial (INSERT) y cada cambio real (UPDATE)
CREATE OR REPLACE TRIGGER trg_orders_status_history
  AFTER INSERT OR UPDATE OF status ON orders
  FOR EACH ROW
  WHEN (OLD.status IS NULL OR NEW.status <> OLD.status)
BEGIN
  INSERT INTO order_status_history (order_id, old_status, new_status)
  VALUES (:NEW.id, :OLD.status, :NEW.status);
END;
/
