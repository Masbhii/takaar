# Takaar REST API Reference

Base path: `/api/v1` · JSON keys: `camelCase` · Timestamps: ISO-8601 UTC (`Z`).  
Interactive Swagger UI: `/swagger-ui.html` (OpenAPI JSON: `/v3/api-docs`).

## Authentication & Roles

Obtain a short-lived HS256 Bearer token (default TTL: 3600s) via `POST /api/v1/auth/login` and send it as:

```http
Authorization: Bearer <accessToken>
```

| Role | Permissions |
|---|---|
| `ADMIN` | All endpoints, master-data mutations, opname complete/cancel, alert acknowledge |
| `STAFF` | Stock movements, opname open/count/preview, label PDFs, all read endpoints |
| `VIEWER` | Read-only endpoints |

## Endpoints

| Method & Path | Roles | Purpose |
|---|---|---|
| `POST /api/v1/auth/login` | Public | Exchange `{username, password}` for `{accessToken, tokenType, expiresInSeconds}` |
| `POST /api/v1/items` | `ADMIN` | Create item (`quantity` starts at `0`, writes `item_audit`; accepts manual `sku` or auto-generated `prefixId`) |
| `GET /api/v1/items` | `VIEWER`, `STAFF`, `ADMIN` | List/search items (`q`, `lowStock`, `active`, `cursor`, `limit`) |
| `GET /api/v1/items/{id}` | `VIEWER`, `STAFF`, `ADMIN` | Fetch item by id with `quantity` and `lowStock` flag |
| `PATCH /api/v1/items/{id}` | `ADMIN` | Update `name`, `unit`, `reorderLevel` (writes JSON diff to `item_audit`) |
| `POST /api/v1/items/{id}/deactivate` | `ADMIN` | Deactivate item (audited; blocks future movements and opname counts) |
| `POST /api/v1/items/{id}/reactivate` | `ADMIN` | Reactivate item (audited) |
| `GET /api/v1/items/{id}/audit` | `VIEWER`, `STAFF`, `ADMIN` | Keyset-paginated master-data audit entries |
| `POST /api/v1/items/{id}/movements` | `STAFF`, `ADMIN` | Record `IN`, `OUT`, or `ADJUSTMENT` (requires `Idempotency-Key` header 8–100 chars; `201` on create, `200` + `Idempotency-Replayed: true` on replay) |
| `GET /api/v1/items/{id}/movements` | `VIEWER`, `STAFF`, `ADMIN` | Keyset-paginated ledger for one item (`type`, `from`, `to`, `cursor`, `limit`) |
| `GET /api/v1/movements` | `VIEWER`, `STAFF`, `ADMIN` | Global keyset-paginated ledger (`type`, `from`, `to`, `cursor`, `limit`) |
| `GET /api/v1/alerts/low-stock` | `VIEWER`, `STAFF`, `ADMIN` | Live list of active items where `quantity <= reorderLevel` |
| `GET /api/v1/alerts` | `VIEWER`, `STAFF`, `ADMIN` | Alert event history (`status=open\|acknowledged\|all`, default `open`) |
| `POST /api/v1/alerts/{id}/acknowledge` | `ADMIN` | Idempotently acknowledge an open low-stock alert |
| `POST /api/v1/opname/sessions` | `STAFF`, `ADMIN` | Open a new stock opname session (max one `OPEN` at a time) |
| `GET /api/v1/opname/sessions` | `VIEWER`, `STAFF`, `ADMIN` | List opname sessions (keyset) |
| `GET /api/v1/opname/sessions/{id}` | `VIEWER`, `STAFF`, `ADMIN` | Get opname session detail with counted lines and variances |
| `PUT /api/v1/opname/sessions/{id}/counts/{itemId}` | `STAFF`, `ADMIN` | Record or overwrite a physical count (snapshots current `systemQty`) |
| `GET /api/v1/opname/sessions/{id}/preview` | `STAFF`, `ADMIN` | Dry-run planned `OPNAME_ADJUSTMENT` deltas and conflicts (no writes) |
| `POST /api/v1/opname/sessions/{id}/complete` | `ADMIN` | Atomically apply variances or roll back all on conflict (`409 OPNAME_CONFLICT`) |
| `POST /api/v1/opname/sessions/{id}/cancel` | `ADMIN` | Cancel an `OPEN` session without modifying stock |
| `GET /api/v1/labels/pdf` | `STAFF`, `ADMIN` | Generate A4 barcode/QR label sheet PDF (Phase 7) |
| `GET /api/v1/sku-prefixes` | `VIEWER`, `STAFF`, `ADMIN` | List configured SKU prefixes (filter `active`; includes `nextPreview` e.g. `MKR-001`) |
| `POST /api/v1/sku-prefixes` · `PATCH /{id}` · `POST /{id}/deactivate` · `/reactivate` | `ADMIN` | Manage letters-only SKU prefixes (`^[A-Z]{2,10}$`, immutable code, soft deactivate) |
| `GET /api/v1/units` | `VIEWER`, `STAFF`, `ADMIN` | List reusable units (seeded with `pcs`, `box`, `pack`, `roll`, `pair`; filter `active`) |
| `POST /api/v1/units` · `PATCH /{id}` · `POST /{id}/deactivate` · `/reactivate` | `ADMIN` | Manage reusable units (case-insensitive unique code, soft deactivate) |
| `GET /api/v1/items/export.csv` | `VIEWER`, `STAFF`, `ADMIN` | Stream filtered items as UTF-8 CSV (`q`, `lowStock`, `active`; max 50,000 rows, OWASP formula-injection safe) |
| `GET /api/v1/movements/export.csv` | `VIEWER`, `STAFF`, `ADMIN` | Stream filtered stock movements as UTF-8 CSV (`itemId`, `type`, `from`, `to`; max 50,000 rows, OWASP formula-injection safe) |
| `GET /actuator/health` | Public | Liveness/readiness probe (`{"status":"UP"}`) |

## Pagination

All list endpoints use keyset pagination on `id DESC`:
- Query params: `limit` (`1`–`100`, default `50`) and opaque `cursor`.
- Response: `{"items": [...], "nextCursor": "<opaque>|null"}`.

## Error Format (RFC 9457 `application/problem+json`)

Every error response includes `status`, `title`, `detail`, and a stable `code`:
- `400`: `IDEMPOTENCY_KEY_REQUIRED`, `VALIDATION_FAILED`
- `401`: `UNAUTHENTICATED`
- `403`: `FORBIDDEN`
- `404`: `ITEM_NOT_FOUND`, `ALERT_NOT_FOUND`, `OPNAME_NOT_FOUND`, `NOT_FOUND`
- `405`: `METHOD_NOT_ALLOWED`
- `409`: `SKU_ALREADY_EXISTS`, `ITEM_INACTIVE`, `INSUFFICIENT_STOCK` (includes `available`, `requested`), `IDEMPOTENCY_KEY_REUSED`, `OPNAME_ALREADY_OPEN`, `OPNAME_NOT_OPEN`, `OPNAME_CONFLICT` (includes `conflicts[]`)
- `415`: `UNSUPPORTED_MEDIA_TYPE`
- `422`: `VALIDATION_FAILED` (includes `errors[]`), `INVALID_CURSOR`, `LABEL_LIMIT_EXCEEDED`
- `500`: `INTERNAL_ERROR` (generic message; details logged server-side only)
