# Business Workflows & Rules

## Booking status machine
```
PENDING   -> ASSIGNED | CONFIRMED | REJECTED | CANCELLED
ASSIGNED  -> CONFIRMED | PENDING (assignee rejected, awaiting reassignment) | ASSIGNED (reassign) | CANCELLED
CONFIRMED -> COMPLETED | CANCELLED
REJECTED, COMPLETED, CANCELLED are terminal.
```
`ACCEPTED` exists in the schema for compatibility, but accepting a request moves it directly to `CONFIRMED`.

## Direct booking and slot reservation policy
- A booking **holds** its availability slot while in PENDING, ACCEPTED, ASSIGNED or CONFIRMED.
- Creating a direct booking locks the Qasai profile and slot row, requires an approved Qasai and an `AVAILABLE` future slot, validates service area and active prices, snapshots item prices, and sets the slot `RESERVED`.
- REJECTED / CANCELLED releases a reserved slot to `AVAILABLE`; COMPLETED is allowed only after the scheduled end time and leaves the slot `BLOCKED`.
- Backstop: `bookings.active_availability_id` is a generated column that equals `availability_id` only while the status holds a slot, with a UNIQUE index. Even a bug or a race in the application cannot create two active bookings for one slot; the loser gets HTTP 409.

## Pricing
- Client never sends prices. Unit prices are read from `qasai_animal_prices` at booking time and **snapshotted** in `booking_items` (with animal name). Later price edits do not alter old bookings.
- `subtotal = quantity × unit_price`, total = sum of subtotals, all `BigDecimal` / `DECIMAL`, scale 2, `HALF_UP`.
- A Qasai price must be > 0, use at most two decimal places, be for an active animal, and fall within an active admin min/max limit.
- Client requests contain animal IDs and quantities, never authoritative prices; server-side totals are PKR `BigDecimal` snapshots.

## Security and implementation boundaries
- Public registration only creates CUSTOMER or QASAI. Admin comes from env seed (`ADMIN_EMAIL`, `ADMIN_PASSWORD`).
- Public Qasai DTOs do not expose CNIC. Document upload/private storage and document review are not implemented yet; admin verification currently uses the registration profile information.
- Refresh tokens and password-reset tokens are stored as SHA-256 hashes; refresh tokens rotate and are revocable.
- Payment processing, admin-assisted booking assignment, notification inbox, and password-reset email delivery remain future work.
