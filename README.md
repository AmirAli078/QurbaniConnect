# QurbaniConnect Backend
Find. Book. Connect. – Qasai booking marketplace (Pakistan, PKR). Java 21, Spring Boot 3.3, MySQL 8.

> **Status: core marketplace MVP implemented.** See `PROGRESS.md` for verified features and remaining integrations; this is not yet a payment-enabled production marketplace.

## Run on Windows with Docker
From PowerShell in the project folder:
```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
docker compose --env-file .env up --build
```
Before starting, replace the example database/admin passwords and JWT secret with strong private values. Keep `.env` out of Git and do not share its contents. Swagger: http://localhost:8080/swagger-ui/index.html · Health: http://localhost:8080/actuator/health.

Stop the containers with `docker compose down`; this keeps the database volume. Do not use `docker compose down -v` unless you intend to delete saved database data.

## Admin bootstrap
The first admin is created at startup from `ADMIN_EMAIL` / `ADMIN_PASSWORD` if no admin exists. There is no public admin registration.

## Demo accounts (development only)
When `SPRING_PROFILES_ACTIVE=dev` (the default for local setup), startup creates a demo customer, two approved Qasai profiles with sample rates and future availability, and one pending Qasai profile for testing admin verification. Seeding is idempotent and preserves any existing demo accounts. Use `DemoPass123!` with these email addresses:

| Role | Email | Notes |
| --- | --- | --- |
| Customer | `demo.customer@qurbaniconnect.test` | Search Qasai, book a slot, and review completed bookings. |
| Approved Qasai | `demo.qasai.ahmed@qurbaniconnect.test` | Karachi; sample rates and slots. |
| Approved Qasai | `demo.qasai.bilal@qurbaniconnect.test` | Lahore; different sample rates and slots. |
| Pending Qasai | `demo.qasai.pending@qurbaniconnect.test` | Use the admin account from `.env` to test approval. |

The sample Qasai rates range from PKR 3,000–3,500 for goats, PKR 3,200–3,800 for sheep, PKR 10,000–12,000 for cows, PKR 11,000–12,500 for bulls, and PKR 20,000–24,000 for camels. These are public test credentials and must never be used in production; the demo accounts are only created under the `dev` profile.

## Web frontend
The responsive frontend is served by Spring Boot from `src/main/resources/static`—no separate Node.js setup is required. Start the app using the local or Docker instructions above, then open http://localhost:8080/.

It includes customer and Qasai registration/sign-in, token refresh and sign-out, customer provider search and direct booking, booking history/cancellation/reviews, Qasai booking/schedule/rate management, and admin dashboards for Qasai verification, booking audit, and price limits. City and area selectors load from the backend catalog.

## Marketplace API
- Public discovery: `/api/v1/public/catalog`, `/api/v1/public/areas`, `/api/v1/public/qasai`.
- Customer: `/api/v1/customers/dashboard`, `/api/v1/bookings/my-bookings`, `/api/v1/bookings/direct`, `/api/v1/reviews`.
- Qasai: `/api/v1/qasai/dashboard`, `/api/v1/qasai/bookings`, `/api/v1/qasai/availability`, `/api/v1/qasai/prices/{categoryId}`.
- Admin: `/api/v1/admin/dashboard`, `/api/v1/admin/qasai/pending`, `/api/v1/admin/bookings`, `/api/v1/admin/price-limits`.
- Full request/response definitions are available in Swagger at http://localhost:8080/swagger-ui/index.html.

## Current boundaries
Direct booking and its lifecycle are implemented; payment processing, admin-assisted estimates/assignment, Qasai document upload/storage, notification inbox, and password-reset email delivery are not integrated yet. For password reset in this setup, obtain the one-time token through the configured server-side process. Do not use shared or placeholder secrets in `.env`, and never commit `.env`.
