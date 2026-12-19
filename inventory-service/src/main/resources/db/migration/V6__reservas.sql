CREATE TABLE reservations (
  order_id    NUMBER(19)    NOT NULL,
  status      VARCHAR2(10)  NOT NULL,
  reason      VARCHAR2(400),
  created_at  TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT pk_reservations        PRIMARY KEY (order_id),
  CONSTRAINT ck_reservations_status CHECK (status IN ('RESERVED', 'REJECTED'))
);

CREATE TABLE reservation_lines (
  order_id  NUMBER(19)   NOT NULL,
  sku       VARCHAR2(20) NOT NULL,
  quantity  NUMBER(10)   NOT NULL,
  CONSTRAINT pk_reservation_lines          PRIMARY KEY (order_id, sku),
  CONSTRAINT fk_reservation_lines_order    FOREIGN KEY (order_id) REFERENCES reservations (order_id),
  CONSTRAINT fk_reservation_lines_product  FOREIGN KEY (sku)      REFERENCES products (sku),
  CONSTRAINT ck_reservation_lines_quantity CHECK (quantity > 0)
);
