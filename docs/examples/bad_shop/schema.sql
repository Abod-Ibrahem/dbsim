--
-- bad_shop: a deliberately flawed schema used to test the auditor.
-- Shaped like `pg_dump --schema-only --no-owner --no-privileges` output.
--
SET statement_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET client_min_messages = warning;

CREATE SCHEMA shop;

CREATE TABLE shop.customers (
    id integer NOT NULL,
    full_name text NOT NULL,
    email text NOT NULL,
    phone1 text,
    phone2 text,
    zip_code character varying(10) NOT NULL,
    city text NOT NULL,
    created_at timestamp without time zone NOT NULL
);

CREATE TABLE shop.accounts (
    id integer NOT NULL,
    customer_id bigint NOT NULL,
    balance double precision NOT NULL,
    status text NOT NULL
);

CREATE TABLE shop.orders (
    id integer NOT NULL,
    customer_id integer NOT NULL,
    order_date date NOT NULL,
    total numeric(12,2) NOT NULL
);

CREATE TABLE shop.order_items (
    order_id integer NOT NULL,
    product_id integer NOT NULL,
    quantity integer NOT NULL,
    unit_price numeric(10,2) NOT NULL
);

CREATE TABLE shop.products (
    id integer NOT NULL,
    name text NOT NULL,
    tags text,
    price numeric(10,2) NOT NULL
);

CREATE TABLE shop.promotions (
    id integer NOT NULL,
    product_id integer NOT NULL,
    start_date date NOT NULL,
    end_date date NOT NULL
);

CREATE TABLE shop.users (
    id integer GENERATED ALWAYS AS IDENTITY,
    email text NOT NULL
);

COMMENT ON TABLE shop.order_items IS 'Order lines (note: no primary key)';

ALTER TABLE ONLY shop.customers  ADD CONSTRAINT customers_pkey  PRIMARY KEY (id);
ALTER TABLE ONLY shop.accounts   ADD CONSTRAINT accounts_pkey   PRIMARY KEY (id);
ALTER TABLE ONLY shop.orders     ADD CONSTRAINT orders_pkey     PRIMARY KEY (id);
ALTER TABLE ONLY shop.products   ADD CONSTRAINT products_pkey   PRIMARY KEY (id);
ALTER TABLE ONLY shop.promotions ADD CONSTRAINT promotions_pkey PRIMARY KEY (id);
ALTER TABLE ONLY shop.users      ADD CONSTRAINT users_pkey      PRIMARY KEY (id);

CREATE INDEX orders_customer_idx      ON shop.orders USING btree (customer_id);
CREATE INDEX orders_customer_date_idx ON shop.orders USING btree (customer_id, order_date);
CREATE INDEX promotions_product_idx   ON shop.promotions USING btree (product_id);

ALTER TABLE ONLY shop.accounts
    ADD CONSTRAINT accounts_customer_fk FOREIGN KEY (customer_id) REFERENCES shop.customers(id);
ALTER TABLE ONLY shop.orders
    ADD CONSTRAINT orders_customer_fk FOREIGN KEY (customer_id) REFERENCES shop.customers(id);
ALTER TABLE ONLY shop.order_items
    ADD CONSTRAINT order_items_order_fk FOREIGN KEY (order_id) REFERENCES shop.orders(id);
ALTER TABLE ONLY shop.order_items
    ADD CONSTRAINT order_items_product_fk FOREIGN KEY (product_id) REFERENCES shop.products(id);
ALTER TABLE ONLY shop.promotions
    ADD CONSTRAINT promotions_product_fk FOREIGN KEY (product_id) REFERENCES shop.products(id);
