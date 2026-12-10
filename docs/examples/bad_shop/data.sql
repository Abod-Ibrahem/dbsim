--
-- bad_shop data, shaped like `pg_dump --data-only --inserts --no-owner` output.
--
SET statement_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);

INSERT INTO shop.customers VALUES (1, 'Ahmad Saleh',   'ahmad@mail.ps',  '0599000001', NULL,         '400', 'Nablus',    '2026-01-05 10:00:00');
INSERT INTO shop.customers VALUES (2, 'Lina Odeh',     'lina@mail.ps',   '0599000002', '0569000002', '400', 'Nablus',    '2026-01-06 11:30:00');
INSERT INTO shop.customers VALUES (3, 'Omar Khalil',   'omar@mail.ps',   NULL,         '0569000003', '401', 'Nablus',    '2026-01-07 09:15:00');
INSERT INTO shop.customers VALUES (4, 'Sara Haddad',   'sara@mail.ps',   '0599000004', NULL,         '970', 'Ramallah',  '2026-01-08 14:45:00');
INSERT INTO shop.customers VALUES (5, 'Yousef Nasser', 'yousef@mail.ps', '0599000005', '0569000005', '970', 'Ramallah',  '2026-01-09 08:00:00');
INSERT INTO shop.customers VALUES (6, 'Huda Ali',      'huda@mail.ps',   NULL,         NULL,         '920', 'Hebron',    '2026-01-10 16:20:00');
INSERT INTO shop.customers VALUES (7, 'Ahmad S.',      'AHMAD@mail.ps',  '0599000007', '0569000007', '920', 'Hebron',    '2026-02-01 12:00:00');
INSERT INTO shop.customers VALUES (8, 'Rami Jaber',    'rami@mail.ps',   '0599000008', NULL,         '400', 'Nablus',    '2026-02-02 13:10:00');

INSERT INTO shop.accounts VALUES (1, 1, 1500.5, 'active');
INSERT INTO shop.accounts VALUES (2, 2, 320,    'active');
INSERT INTO shop.accounts VALUES (3, 3, 0,      'frozen');
INSERT INTO shop.accounts VALUES (4, 4, 75.25,  'active');
INSERT INTO shop.accounts VALUES (5, 5, 980,    'frozen');

INSERT INTO shop.products VALUES (1, 'Cotton T-shirt', 'clothes,cotton,summer', 25.00);
INSERT INTO shop.products VALUES (2, 'Wool Scarf',     'clothes,wool,winter',   18.50);
INSERT INTO shop.products VALUES (3, 'Olive Oil 1L',   'food,olive',            12.00);
INSERT INTO shop.products VALUES (4, 'Zaatar 250g',    'food',                  6.75);
INSERT INTO shop.products VALUES (5, 'Ceramic Mug',    NULL,                    9.90);

INSERT INTO shop.orders VALUES (1, 1, '2026-03-01', 43.50);
INSERT INTO shop.orders VALUES (2, 1, '2026-03-04', 12.00);
INSERT INTO shop.orders VALUES (3, 2, '2026-03-02', 31.75);
INSERT INTO shop.orders VALUES (4, 2, '2026-03-06', 9.90);
INSERT INTO shop.orders VALUES (5, 4, '2026-03-03', 50.00);

INSERT INTO shop.order_items VALUES (1, 1, 1,  25.00);
INSERT INTO shop.order_items VALUES (1, 2, 1,  18.50);
INSERT INTO shop.order_items VALUES (2, 3, 1,  12.00);
INSERT INTO shop.order_items VALUES (3, 1, 3,  23.00);
INSERT INTO shop.order_items VALUES (3, 4, 2,  6.75);
INSERT INTO shop.order_items VALUES (4, 5, -2, 9.90);
INSERT INTO shop.order_items VALUES (5, 99, 2, 25.00);

INSERT INTO shop.promotions VALUES (1, 1, '2026-06-01', '2026-06-30');
INSERT INTO shop.promotions VALUES (2, 3, '2026-07-15', '2026-07-01');

INSERT INTO shop.users OVERRIDING SYSTEM VALUE VALUES (1, 'ahmad@mail.ps');
INSERT INTO shop.users OVERRIDING SYSTEM VALUE VALUES (2, 'lina@mail.ps');
SELECT pg_catalog.setval('shop.users_id_seq', 2, true);
