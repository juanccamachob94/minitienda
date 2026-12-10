-- Catálogo: cambia poco
CREATE TABLE products (
  sku          VARCHAR2(20)  NOT NULL,
  name         VARCHAR2(100) NOT NULL,
  description  VARCHAR2(400),
  category     VARCHAR2(40)  NOT NULL,
  price        NUMBER(10,2)  NOT NULL,
  created_at   TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_products       PRIMARY KEY (sku),
  CONSTRAINT ck_products_price CHECK (price > 0)
);

-- Stock: cambia mucho, por eso va en otra tabla
CREATE TABLE stock (
  sku          VARCHAR2(20)  NOT NULL,
  available    NUMBER(10)    DEFAULT 0 NOT NULL,
  reserved     NUMBER(10)    DEFAULT 0 NOT NULL,
  updated_at   TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_stock           PRIMARY KEY (sku),
  CONSTRAINT fk_stock_product   FOREIGN KEY (sku) REFERENCES products (sku),
  CONSTRAINT ck_stock_available CHECK (available >= 0),
  CONSTRAINT ck_stock_reserved  CHECK (reserved >= 0)
);
