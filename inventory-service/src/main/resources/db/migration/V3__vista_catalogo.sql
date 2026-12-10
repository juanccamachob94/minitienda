-- Lo que lee Java: el producto con su stock, en una sola "tabla"
CREATE OR REPLACE VIEW v_catalog AS
SELECT p.sku, p.name, p.description, p.category, p.price,
        s.available, s.reserved
  FROM products p
  JOIN stock s ON s.sku = p.sku;
