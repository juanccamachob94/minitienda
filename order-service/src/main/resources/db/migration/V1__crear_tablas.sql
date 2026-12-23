-- Pedido: la cabecera
CREATE TABLE orders (
  id              NUMBER(19)     GENERATED ALWAYS AS IDENTITY,
  customer_email  VARCHAR2(200)  NOT NULL,
  status          VARCHAR2(10)   DEFAULT 'PENDING' NOT NULL,
  status_reason   VARCHAR2(400),
  total           NUMBER(12,2)   NOT NULL,
  created_at      TIMESTAMP      DEFAULT SYSTIMESTAMP NOT NULL,
  updated_at      TIMESTAMP      DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_orders        PRIMARY KEY (id),
  CONSTRAINT ck_orders_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
  CONSTRAINT ck_orders_total  CHECK (total >= 0)
);

-- "Mis pedidos": filtra por cliente y ordena por fecha con el mismo índice
CREATE INDEX ix_orders_customer ON orders (customer_email, created_at);

-- Líneas del pedido
CREATE TABLE order_items (
  id          NUMBER(19)    GENERATED ALWAYS AS IDENTITY,
  order_id    NUMBER(19)    NOT NULL,
  sku         VARCHAR2(20)  NOT NULL,
  quantity    NUMBER(10)    NOT NULL,
  unit_price  NUMBER(10,2)  NOT NULL,
  line_total  NUMBER(12,2)  GENERATED ALWAYS AS (quantity * unit_price) VIRTUAL,
  CONSTRAINT pk_order_items          PRIMARY KEY (id),
  CONSTRAINT fk_order_items_order    FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT uq_order_items_sku      UNIQUE (order_id, sku),
  CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
  CONSTRAINT ck_order_items_price    CHECK (unit_price > 0)
);

-- Historial de estados (lo llena un trigger)
CREATE TABLE order_status_history (
  id          NUMBER(19)    GENERATED ALWAYS AS IDENTITY,
  order_id    NUMBER(19)    NOT NULL,
  old_status  VARCHAR2(10),
  new_status  VARCHAR2(10)  NOT NULL,
  changed_at  TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_order_status_history PRIMARY KEY (id),
  CONSTRAINT fk_status_history_order FOREIGN KEY (order_id) REFERENCES orders (id)
);

CREATE INDEX ix_status_history_order ON order_status_history (order_id);

-- Outbox: eventos pendientes de publicar en Kafka
CREATE TABLE outbox (
  id            NUMBER(19)     GENERATED ALWAYS AS IDENTITY,
  aggregate_id  NUMBER(19)     NOT NULL,
  event_type    VARCHAR2(50)   NOT NULL,
  topic         VARCHAR2(100)  NOT NULL,
  payload       CLOB           NOT NULL,
  created_at    TIMESTAMP      DEFAULT SYSTIMESTAMP NOT NULL,
  published_at  TIMESTAMP,
  CONSTRAINT pk_outbox         PRIMARY KEY (id),
  CONSTRAINT ck_outbox_payload CHECK (payload IS JSON)
);

-- Lo pendiente (published_at NULL) en orden de id
CREATE INDEX ix_outbox_pending ON outbox (published_at, id);
