-- Los usuarios de aplicación viven en la PDB FREEPDB1, no en la raíz
ALTER SESSION SET CONTAINER = FREEPDB1;


-- Esquema de order-service (user y schema orders; password: orders_pwd)
CREATE USER orders IDENTIFIED BY orders_pwd
  DEFAULT TABLESPACE users
  QUOTA UNLIMITED ON users;

GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
    CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE
  TO orders;


-- Esquema de inventory-service (user y schema inventory; password: inventory_pwd)
CREATE USER inventory IDENTIFIED BY inventory_pwd
  DEFAULT TABLESPACE users
  QUOTA UNLIMITED ON users;

GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
    CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE
  TO inventory;

