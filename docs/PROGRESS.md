# order-service — Progress log

Short log, updated after every finished step (see `CLAUDE.md`). Newest step at the bottom of "Done".

## Done

### Day 1 — Skeleton and entities ✅
- Compose (`order_db` on 5433), Flyway V1, `Order` / `OrderItem` / `OrderStatusHistory`, `OrderStatus` with tests.
- Abdelrahman: Lombok entities, `OrderMapper` (Order behaviour), config server import, Docker Compose.

### Day 2 — order ↔ cart ✅ (2026-12-29 → 2026-12-31)
**In cart-service** (Otloob/cart-service#4, merged):
- `GET /internal/v1/carts/{userId}/checkout-quote`: priced cart + `version`. **422** `CART_EMPTY`, or
  `CART_NOT_READY_FOR_CHECKOUT` with `reason` (`RESTAURANT_CLOSED`, `ITEM_UNAVAILABLE`, `DELIVERY_LOCATION_MISSING`,
  `DELIVERY_NOT_AVAILABLE`, `PRICE_CHANGED`).
- `POST /api/v1/carts/current/accept-prices`: the customer accepts new prices, clears `PRICE_CHANGED`.
- `POST /internal/v1/carts/{userId}/consume` `{expectedVersion, orderId}`: **204** deleted (or already gone),
  **409** `CART_CHANGED_SINCE_QUOTE` (cart kept). Atomic Lua script in Redis, idempotent.

**In order-service** (PR #1, merged):
- `client/cart/CartClient`: `getCheckoutQuote(userId)` and `consume(userId, version, orderId)`.
  422 → `CartNotReadyForCheckoutException` (code + reason); down / timeout / other status → `CartServiceUnavailableException`.
- `CartQuote` record (tolerant reader), `clients.cart.url` in `application.yaml`.
- Verified: `CartClientTest` (9 tests, fake HTTP cart) + a live run against the real cart-service.

**Merged from Abdelrahman** (PR #2): merchant endpoints, `RestaurantClient`, V2 migration (`delivery_fee`,
`delivery_address`, `notes`, `payment_id`, `cart_id`, `driver_id`, `order_items.options`), `GlobalExceptionHandler`,
`ApiResponse`, `ActorType`, `OrderStatus` transitions to `DELIVERED`, `OrderEvent` / `OrderEventPublisher` (logging only).
Full suite after merge: **80 tests green**.

**Concepts learned:** service-to-service HTTP call, internal API (never routed by the gateway), 4xx vs 5xx
(pass 422 through, everything else → 503), timeouts and cascading failure, tolerant reader, each service owns its
own DTO copy, optimistic concurrency with a version, idempotency, testing with a fake server (Arrange → Act → Assert),
branches / merge / conflicts.

### Day 3 — `POST /api/v1/orders` (in progress)
- [x] **Step 1: V4 migration** (was V3; renumbered after the outbox V3 from #3) (2026-12-31). `orders` got `service_fee`, `small_order_fee`, `tax`, `promo_discount`, `tip`
  (default 0, never negative) and `cart_version` (null for old orders), plus the fields in `Order`.
  Verified: 82 tests green (`QuoteAmountsMigrationTest` runs all migrations on an empty database and refuses a
  negative tax) + the app started on real Postgres 16 with V1→V4 applied.
  Concepts: snapshot, additive migration (old rows keep working), CHECK constraint as the last line of defence.
- [x] **Step 2: V5 migration (was V4), customer ID is `Long`** (2026-12-31). `orders.customer_id` is `BIGINT`; `Order.customerId`,
  `OrderMapper.createOrder` and `OrderEvent.userId` are `Long`. Merchant controller, service and client not touched.
  Verified: 83 tests green + on real Postgres 16: V5 applied on an empty table, and on a copy with an old order it
  stopped and rolled back (order kept).
  Concepts: the owner of an ID decides its type, destructive vs additive migration, fail loudly, transactional DDL.
- [x] **Step 3: cart errors in `GlobalExceptionHandler`** (2026-12-31). `CartNotReadyForCheckoutException` → 422 with
  cart's `code` + `reason`; `CartServiceUnavailableException` → 503 `CART_SERVICE_UNAVAILABLE`.
  Verified: 86 tests green (3 new in `GlobalExceptionHandlerTest`); no endpoint uses them yet (step 5).
  Concepts: custom exception = what happened, global handler = how to answer over HTTP, try/catch only where we can act.
- [x] **Merged `main` (Abdelrahman's #3: Kafka outbox + delivery events)** (2027-01-02). His outbox took V3, so ours
  became V4/V5; 3 of his tests now pass a `Long` customer id. The migration tests run on **real Postgres 16 via
  Testcontainers** (H2 can't read his partial index; skipped without Docker).
  Verified: 113 tests green; a duplicate V3 on purpose makes the migration test fail.
  Concepts: a semantic conflict (Git merges cleanly, the app still breaks), Testcontainers vs an H2 imitation.
- [x] **Step 4: `OrderService.checkout(customerId, deliveryAddress)`** (2027-01-02). Quote → `OrderMapper.fromQuote`
  (copies every amount, never `addItem`, which recalculates) → saved as `PENDING_PAYMENT`. No Kafka event before payment.
  Verified: 116 tests green (3 new in `OrderServiceTest`, one with a refused cart: nothing saved). Not run live yet (step 5).
  Concepts: thin service, no DB transaction around an HTTP call, mocks for neighbours and the real class for the logic.
- [x] **Step 5a: `POST /api/v1/orders`** (2027-01-02). `OrderController` + `CreateOrderRequest` (address only, never prices)
  + `CustomerOrderResponse`; answers 201.
  Verified: 120 tests green (4 new in `OrderControllerTest`) + live with the real cart-service and Postgres 16: 201 and the
  saved row matches the cart (total 44312), empty cart 422, no location 422 with `reason`, cart down 503.
  Concepts: DTO vs entity, never trust prices from the client, `@Valid`, 201 Created.
- [x] **Step 5b: `Idempotency-Key`** (2027-01-02). Required `UUID` header; V6 adds `orders.idempotency_key`, unique per
  customer. `OrderService.checkout` returns the existing order for a known key; if two taps race, the database refuses
  the second and it gets the first order back.
  Verified: 123 tests green (incl. two simultaneous requests) + on real Postgres 16: 5 taps at once = 1 order (4 refused).
  Concepts: idempotency, race condition (check-then-insert is not enough), unique constraint as the referee.

## Next: Day 3 — `POST /api/v1/orders` (branch `feat/order-create`, from `main`)
Goal: the customer taps "Order", and an order is saved as `PENDING_PAYMENT` with the cart's exact prices.
1. ~~V4 migration: fee columns + `cart_version`~~ ✅
2. ~~V5 migration: `customer_id` → `BIGINT`, customer ID is `Long` in code~~ ✅
3. ~~`GlobalExceptionHandler`: cart errors → 422 / 503~~ ✅
4. ~~`OrderService.checkout`: quote → order → `PENDING_PAYMENT`~~ ✅
5. a. ~~`POST /api/v1/orders`~~ ✅
   b. ~~`Idempotency-Key`~~ ✅
6. Tests (service + controller, including failure cases) → PR.

Later: Day 4 payment (`PaymentClient` → payment-service `POST /api/payments/internal-checkout` → `checkoutUrl`),
Day 5 payment succeeded → `PLACED` → `cartClient.consume` → `ORDER_PLACED` on Kafka.

## Decisions
| Decision | Why |
|---|---|
| **User IDs are `Long`** in every service, as auth-service creates them (team agreed). | The service that creates the ID owns its format. |
| **payment-service gets the billing data (name, phone, email, address) from user-service itself.** order only sends order id, amount, currency, user id. | Billing data is Paymob's need, not order's. |
| Restaurant and menu item IDs are **`UUID`** (checked in restaurant-service); `rst_1` is only stub data in cart. | Same rule: the owner of the ID decides. |
| **Kafka** for all events (no RabbitMQ). | One broker for the platform; delivery-service already uses it. |
| Order amounts are **copied from the cart quote**, never recalculated in order. | cart-service owns pricing; the customer must pay what the cart showed. |
| The **customer sends the delivery address** in the order request. | The quote has no address; no extra service to depend on. |
| `PRICE_CHANGED` **blocks** checkout until the customer calls accept-prices. | The customer must see the new price before paying. |
| Clear the cart with `consume` + expected version **after payment succeeds**, over HTTP for now. | Never delete items added after the order; keep the cart if payment fails. |
| `consume` 409 is **not an error** for order (log and continue). | The order is already paid; the cart matters less. |

## Changes from the original plan (artifact)
- Payment is **Paymob** (`checkoutUrl`), not Stripe `clientSecret`.
- Checkout quote is computed live (no stored quote table); consume uses the cart **version** instead of a quote id.
- Events on **Kafka** (decided), via `OrderEventPublisher` → outbox table → `OutboxRelay` (topic `order.events`).
  Call `publish` inside the transaction that changes the order, or it fails (`Propagation.MANDATORY`).
- `cart_id` from the plan has no source: cart is keyed by user id → use `cart_version`.

## Open questions
- Merchant user IDs are still `UUID` (`X-User-Id` in `MerchantOrderController`, `MerchantOrderService`,
  `RestaurantClient.isOwner`, `order_status_history.actor_id`). Abdelrahman changes them to `Long` when it suits him.
  Until then the first history row of an order has `actor_id` null (the customer is `orders.customer_id`).
- restaurant-service reads `X-User-Id` and stores `owner_id` as `UUID`, but auth-service creates `Long` user IDs, so
  merchant requests will fail there. Its owner must change it.
- restaurant-service has no `POST /internal/v1/restaurants/{id}/menu-snapshot` yet (cart uses a WireMock stub), and its
  prices are `Double`, not piasters. Without it no real cart can be priced.
- There is no promotion-service repo, so promos only work against the stub.
- The quote has option IDs but no option names, so `order_items.options` holds IDs and the restaurant cannot read them.
  cart-service should add the names to the quote.
- The cart stub uses `rst_1` / `itm_burger`; order needs `UUID`s, so change the stub data (the step 5a live run
  used a temporary UUID stub).
- A local `order_db` created before the #3 merge has the old V3/V4 and Flyway refuses it: `docker compose down -v`.
- Port 8085 is used by both cart-service and api-gateway in `otlob-configs`.
- `/internal/**` endpoints have no service-to-service auth yet.
- `otlob-configs/order-service.yml` needs `clients.cart.url` (and `clients.restaurant.url`).
- `PaymentMethod` still has `WALLET` and `CASH`; the plan is card only.
- Only the two migration tests run the Flyway files (real Postgres); the other tests use H2 `create-drop`.
