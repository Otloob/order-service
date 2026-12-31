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

## Next: Day 3 — `POST /api/v1/orders` (branch `feat/order-create`, from `main`)
Goal: the customer taps "Order", and an order is saved as `PENDING_PAYMENT` with the cart's exact prices.
1. **V3 migration**:
   - `customer_id` → `BIGINT` (user IDs are Long, see Decisions).
   - Fee columns from the quote: `service_fee`, `small_order_fee`, `tax`, `promo_discount`, `tip`.
   - `cart_version BIGINT` (cart has no id; the version is what `consume` needs).
2. Code that still uses `UUID` for users moves to `Long`: `Order.customerId`, `OrderMapper.createOrder`,
   `OrderStatusHistory.actorId`, `OrderEvent.userId`, and in the merchant code (`X-User-Id` headers,
   `RestaurantClient.isOwner`, `MerchantOrderService`). The merchant part is Abdelrahman's, so tell him before changing it.
3. `GlobalExceptionHandler`: `CartNotReadyForCheckoutException` → 422 (keep code + reason),
   `CartServiceUnavailableException` → 503.
4. `OrderService.checkout(userId)`: quote → build the order (lines and **all amounts copied from the quote**,
   never recalculated) → save `PENDING_PAYMENT`.
5. `POST /api/v1/orders` (user from `X-User-Id` until JWT) + `Idempotency-Key` header, so a double tap creates one order.
6. Tests (service + controller, including failure cases) → PR.

Later: Day 4 payment (`PaymentClient` → payment-service `POST /api/payments/internal-checkout` → `checkoutUrl`),
Day 5 payment succeeded → `PLACED` → `cartClient.consume` → `ORDER_PLACED` on Kafka.

## Decisions
| Decision | Why |
|---|---|
| **User IDs are `Long`** in every service, as auth-service creates them (team agreed). | The service that creates the ID owns its format. |
| **payment-service gets the billing data (name, phone, email, address) from user-service itself.** order only sends order id, amount, currency, user id. | Billing data is Paymob's need, not order's. |
| **Kafka** for all events (no RabbitMQ). | One broker for the platform; delivery-service already uses it. |
| Order amounts are **copied from the cart quote**, never recalculated in order. | cart-service owns pricing; the customer must pay what the cart showed. |
| `PRICE_CHANGED` **blocks** checkout until the customer calls accept-prices. | The customer must see the new price before paying. |
| Clear the cart with `consume` + expected version **after payment succeeds**, over HTTP for now. | Never delete items added after the order; keep the cart if payment fails. |
| `consume` 409 is **not an error** for order (log and continue). | The order is already paid; the cart matters less. |

## Changes from the original plan (artifact)
- Payment is **Paymob** (`checkoutUrl`), not Stripe `clientSecret`.
- Checkout quote is computed live (no stored quote table); consume uses the cart **version** instead of a quote id.
- Events on **Kafka** (decided), via `OrderEventPublisher` (logging implementation until Kafka is wired).
- `cart_id` from the plan has no source: cart is keyed by user id → use `cart_version`.

## Open questions
- restaurant and menu item IDs: the cart stubs use strings (`rst_1`, `itm_burger`) but `restaurant_id` / `item_id`
  in order are `UUID`. Check restaurant-service's real ID type before Day 3 live tests.
- Port 8085 is used by both cart-service and api-gateway in `otlob-configs`.
- `/internal/**` endpoints have no service-to-service auth yet.
- `otlob-configs/order-service.yml` needs `clients.cart.url` (and `clients.restaurant.url`).
- `PaymentMethod` still has `WALLET` and `CASH`; the plan is card only.
- Tests use H2 with `create-drop`, so Flyway migrations are not tested.
