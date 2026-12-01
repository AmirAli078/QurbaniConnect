# QurbaniConnect Backend – Progress Tracker

Last updated: 2026-11-30. Core direct-booking marketplace MVP is implemented; see remaining production work below.

## Environment
Docker Desktop is available and runs Java/Maven in the build image. Host Maven and Node.js are not on `PATH`; neither is required to build/run the Docker-served frontend.

## Verification
| Check | Result |
|---|---|
| Docker Maven package (Java 21) including unit tests | PASS |
| `MarketplaceServiceTest` booking total/slot reservation and admin price-boundary cases | PASS |
| Frontend JavaScript syntax check | PASS |
| Docker app health, homepage/static assets, Swagger, public catalog/area/search endpoints | PASS |
| Unauthenticated customer dashboard request | HTTP 401 as expected |
| Full role-based browser end-to-end and concurrent database test | NOT RUN |

## Implemented
- [x] Docker Compose backend/MySQL startup, Flyway schema/reference seeds, and schema validation.
- [x] JWT auth: customer/Qasai registration, login, refresh/logout, profile, and password reset token endpoints.
- [x] Public catalog, city/area lookup, approved Qasai search, rates, availability, and review display.
- [x] Customer dashboard, direct bookings with rate snapshots, cancellation, and completed-booking reviews.
- [x] Qasai dashboard, availability creation/blocking, platform-bounded rates, and accept/reject/complete actions.
- [x] Admin dashboard, Qasai approve/reject/suspend, booking audit, and per-category price limits.
- [x] Role-based endpoint authorization and responsive static frontend served from Spring Boot.
- [x] Booking transition/history, row locks, overlap checks, and schema-level active-slot uniqueness guard.

## Remaining work / boundaries
- Payment processing and admin-assisted estimate/assignment workflows are not implemented.
- Qasai verification document upload/private storage, notification inbox, and password-reset email delivery are not integrated.
- Add Testcontainers concurrency/integration coverage, authenticated browser end-to-end tests, and a Postman collection.
- Review production deployment settings, rate limiting, operational logging, and secret rotation before exposing the service publicly.
