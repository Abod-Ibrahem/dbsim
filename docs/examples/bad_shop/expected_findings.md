# bad_shop — expected audit findings

Fixture for `BadShopAuditIT`. The schema and data were restored into PostgreSQL 16 with the pipeline
order from `05-auditor.md §2` (schema without FKs → data → FKs one by one): every statement succeeds
except `order_items_product_fk` (orphan `product_id = 99`). Single-column functional dependencies that
hold in the data (X not a key and not all-distinct, Y not a key and not all-distinct): **only**
`customers.zip_code → city` (verified by query).

## object_ref format (use exactly this, tests compare strings)

| Target | Format | Example |
|---|---|---|
| table | `schema.table` | `shop.order_items` |
| column | `schema.table.column` | `shop.accounts.balance` |
| column set / FK columns | `schema.table(col1,col2)` | `shop.accounts(customer_id)` |
| index or constraint | `schema.name` | `shop.orders_customer_idx` |
| functional dependency | `schema.table(lhs->rhs)` | `shop.customers(zip_code->city)` |
| workload template | `template` or `template: schema.table[.column]` | `transfer: shop.accounts.balance` |

## Run 1 — input level 1 (`schema.sql` only)

| Rule | object_ref | Why |
|---|---|---|
| S001 | `shop.order_items` | no primary key |
| S002 | `shop.accounts(customer_id)` | bigint → customers.id integer |
| S003 | `shop.accounts(customer_id)` | FK without index |
| S003 | `shop.order_items(order_id)` | FK without index |
| S003 | `shop.order_items(product_id)` | FK without index (FK exists at level 1) |
| S004 | `shop.orders_customer_idx` | left prefix of `orders_customer_date_idx` |
| S005 | `shop.accounts.balance` | double precision for money |
| S006 | `shop.customers.created_at` | timestamp without time zone |
| S007 | `shop.accounts.status` | status text without CHECK/enum/FK |
| S012 | `shop.customers(phone1,phone2)` | repeating group |

Exactly 10 findings. Not expected: S008–S011 (no FK cycles, no cascades, no EAV, no polymorphic pairs).

## Run 2 — input level 3 (`schema.sql` + `data.sql` + `workload.yaml`)

All of run 1 **except** `S003 shop.order_items(product_id)` (the FK could not be created because of
orphans, so there is no FK to index), plus:

| Rule | object_ref | Why |
|---|---|---|
| D002 | `shop.order_items_product_fk` | 1 orphan row (`product_id = 99`) — FK failed during restore |
| D003 | `shop.customers.email` | `ahmad@mail.ps` twice (case-insensitive), no UNIQUE |
| D005 | `shop.promotions(start_date,end_date)` | 1 row with end before start |
| D005 | `shop.order_items.quantity` | 1 negative quantity |
| N001 | `shop.products.tags` | 75 % of values are comma-separated lists |
| N003 | `shop.customers(zip_code->city)` | transitive dependency id → zip_code → city (confidence < 1) |
| C001 | `transfer: shop.accounts.balance` | read `bal` without FOR UPDATE at READ COMMITTED, write `:bal - :amount` |
| C003 | `transfer: shop.accounts` | two point locks on accounts by different params (`:from_id`, `:to_id`) |
| C004 | `register: shop.users.email` | count check then INSERT, no UNIQUE on users.email |
| C005 | `place_order: shop.orders.id` | `max(id) + 1` key generation |
| C006 | `monthly_report` | REPEATABLE READ without retry |
| P002 | `find_customer: shop.customers.email` | `lower(email)` without expression index |
| P004 | `list_orders` | `OFFSET :offset` |

Exactly 9 + 13 = **22 findings**. Not expected: D004 (no table has ≥ 50 rows), N002 (no composite
keys), P001 (tables are tiny), C002 (stretch rule, disabled).

If the implementation reports anything else, first check the data (accidental dependencies are easy
to create), then the rule; update this file only with a written justification.
