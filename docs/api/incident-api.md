# OpsPilot AI — Incident Management REST API Reference

This document describes the stable REST API contract for the OpsPilot AI Incident Management module, including the framework-independent `PageResponse<T>` pagination format, unified filtering and sorting, archived incident listing, workflow mutations, and standard error responses.

> **OpenAPI / Springdoc Status:** `springdoc-openapi` is not currently installed in `pom.xml` and was intentionally not added during Stage C. Interactive OpenAPI 3 / Swagger UI generation is recommended as a dedicated future milestone once Springdoc compatibility with Spring Boot 4.2.0 is validated.

---

## 1. Standard Pagination Contract (`PageResponse<T>`)

Every paginated endpoint returns a stable, framework-independent JSON envelope defined by `com.opspilot.ai.common.dto.PageResponse<T>`. Spring Data internal pagination structures (`PageImpl`, `pageable`, `sort`, `numberOfElements`) are not exposed.

### Fields

| Field | Type | Description |
| :--- | :--- | :--- |
| `items` | `T[]` | Items on the current page (always an array; `[]` when empty). |
| `page` | `integer` | Zero-based current page index. |
| `size` | `integer` | Requested page size (between `1` and `100`). |
| `totalElements` | `integer` | Total number of matching records across all pages. |
| `totalPages` | `integer` | Total number of pages (`0` when no elements match). |
| `first` | `boolean` | `true` if this is the first page. |
| `last` | `boolean` | `true` if this is the last page. |
| `hasNext` | `boolean` | `true` if a subsequent page exists. |
| `hasPrevious` | `boolean` | `true` if a previous page exists. |

### TypeScript Interface Reference (React Frontend)

```ts
export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  hasNext: boolean;
  hasPrevious: boolean;
}
```

### Pagination Constraints

- `page`: must be `>= 0` (HTTP `400` if negative or non-numeric).
- `size`: must be between `1` and `100` inclusive (HTTP `400` if `<= 0`, `> 100`, or non-numeric).

---

## 2. Unified Active Incident Listing

`GET /api/incidents`

Returns a paginated, filtered, and deterministically sorted page of **active** (non-archived) incidents (`archivedAt IS NULL`). Archived incidents are never returned by this endpoint.

### Query Parameters

| Parameter | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `severity` | `Severity` (`P1`, `P2`, `P3`, `P4`) | No | — | Filter by exact severity. Invalid values return HTTP `400`. |
| `status` | `IncidentStatus` (`REPORTED`, `ACKNOWLEDGED`, `INVESTIGATING`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`) | No | — | Filter by exact lifecycle status. Invalid values return HTTP `400`. |
| `assigneeName` | `string` | No | — | Filter by assignee name (trimmed; blank values ignored). |
| `title` | `string` | No | — | Case-insensitive partial title search (`%`, `_`, `\` safely escaped; blank values ignored). |
| `page` | `integer` | No | `0` | Zero-based page index (`>= 0`). |
| `size` | `integer` | No | `20` | Page size (`1`–`100`). |
| `sortBy` | `string` | No | `id` | Sort field from the allowlist: `id`, `title`, `severity`, `status`, `assigneeName`, `createdAt`, `updatedAt`. |
| `direction` | `string` | No | `desc` | Sort direction: `asc` or `desc` (case-insensitive). |

**Deterministic Tie-Breaker:** When `sortBy` is any field other than `id`, the service automatically appends `id` in the same sort direction as a secondary tie-breaker so pagination never skips or duplicates rows.

### Example Request

```http
GET /api/incidents?severity=P1&status=INVESTIGATING&assigneeName=Aslam&title=Database&page=0&size=20&sortBy=createdAt&direction=desc
```

### Example Success Response (`200 OK`)

```json
{
  "items": [
    {
      "id": 12,
      "version": 2,
      "title": "Database Connection Pool Exhaustion",
      "description": "Primary PostgreSQL connection pool saturated under peak load",
      "severity": "P1",
      "status": "INVESTIGATING",
      "assigneeName": "Aslam",
      "assigneeRole": "Backend Engineer",
      "createdAt": "2026-04-10T09:30:15",
      "updatedAt": "2026-04-10T10:15:00",
      "archivedAt": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true,
  "hasNext": false,
  "hasPrevious": false
}
```

---

## 3. Archived Incident Listing

`GET /api/incidents/archived`

Returns a paginated page of **archived** (soft-deleted) incidents (`archivedAt IS NOT NULL`), sorted deterministically by `archivedAt DESC, id DESC`. Active incidents never appear in these results.

### Query Parameters

| Parameter | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `page` | `integer` | No | `0` | Zero-based page index (`>= 0`). |
| `size` | `integer` | No | `20` | Page size (`1`–`100`). |

### Example Request

```http
GET /api/incidents/archived?page=0&size=20
```

### Example Success Response (`200 OK`)

```json
{
  "items": [
    {
      "id": 42,
      "version": 4,
      "title": "Legacy Queue Saturation",
      "description": "Message backlog cleared and incident archived",
      "severity": "P2",
      "status": "CLOSED",
      "assigneeName": "Aslam",
      "assigneeRole": "Backend Engineer",
      "createdAt": "2026-04-01T09:15:30",
      "updatedAt": "2026-04-02T14:20:45",
      "archivedAt": "2026-04-03T16:45:10"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true,
  "hasNext": false,
  "hasPrevious": false
}
```

---

## 4. Incident Details & Audit History

### Retrieve Single Active Incident

`GET /api/incidents/{id}`

Returns `200 OK` with `IncidentResponse`, or `404 Not Found` if the incident does not exist or has been archived.

### Retrieve Paginated Incident History

`GET /api/incidents/{id}/history`

Returns a `PageResponse<IncidentHistoryResponse>` ordered newest-first (`changedAt DESC, id DESC`). History remains readable for both active and archived incidents.

| Parameter | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `id` (path) | `integer` | Yes | — | Positive incident ID (`> 0`). Returns `404` if nonexistent. |
| `page` | `integer` | No | `0` | Zero-based page index (`>= 0`). |
| `size` | `integer` | No | `20` | Page size (`1`–`100`). |

### Example Success Response (`200 OK`)

```json
{
  "items": [
    {
      "id": 20,
      "incidentId": 42,
      "eventType": "STATUS_CHANGED",
      "previousStatus": "REPORTED",
      "newStatus": "INVESTIGATING",
      "previousAssigneeName": null,
      "previousAssigneeRole": null,
      "newAssigneeName": null,
      "newAssigneeRole": null,
      "reason": "APM traces confirm DB pool saturation",
      "actorName": "Aslam",
      "actorType": "HUMAN",
      "changedAt": "2026-04-10T10:00:15"
    },
    {
      "id": 19,
      "incidentId": 42,
      "eventType": "CREATED",
      "previousStatus": null,
      "newStatus": "REPORTED",
      "previousAssigneeName": null,
      "previousAssigneeRole": null,
      "newAssigneeName": "Aslam",
      "newAssigneeRole": "Backend Engineer",
      "reason": null,
      "actorName": "SYSTEM",
      "actorType": "SYSTEM",
      "changedAt": "2026-04-10T09:00:15"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 2,
  "totalPages": 1,
  "first": true,
  "last": true,
  "hasNext": false,
  "hasPrevious": false
}
```

---

## 5. Mutation & Workflow Endpoints Summary

All mutation endpoints are unchanged from Stage B:

| Method & Path | Purpose | Concurrency Control | Success Status |
| :--- | :--- | :--- | :--- |
| `POST /api/incidents` | Create incident (initializes `REPORTED` + `CREATED` history) | Initial `version = 0` | `201 Created` |
| `PUT /api/incidents/{id}` | Update incident details (records `REASSIGNED` history if assignee changed) | Requires `expectedVersion` (`>= 0`) | `200 OK` |
| `DELETE /api/incidents/{id}` | Soft-archive incident (sets `archivedAt` + `ARCHIVED` history) | Active incidents only | `204 No Content` |
| `PATCH /api/incidents/{id}/status` | Transition lifecycle status + `STATUS_CHANGED` history | Requires `expectedVersion` (`>= 0`) | `200 OK` |
| `POST /api/incidents/{id}/reopen` | Reopen `RESOLVED` -> `INVESTIGATING` + `REOPENED` history | Requires `expectedVersion` (`>= 0`) | `200 OK` |
| `PATCH /api/incidents/{id}/assignee` | Reassign owner + `REASSIGNED` history (no-op if unchanged) | Requires `expectedVersion` (`>= 0`) | `200 OK` |

---

## 6. Deprecated Legacy Endpoints (Backward Compatibility)

The following legacy endpoints remain temporarily active during the transition and delegate directly to the same service methods. New integrations should use the consolidated primary endpoints:

| Deprecated Endpoint | Replacement | Notes |
| :--- | :--- | :--- |
| `GET /api/incidents/paginated?page=0&size=10` | `GET /api/incidents?page=0&size=20` | Now returns `PageResponse<IncidentResponse>`. |
| `GET /api/incidents/filter/paginated?...` | `GET /api/incidents?...` | Now returns `PageResponse<IncidentResponse>`. |
| `GET /api/incidents/archived/paginated?page=0&size=10` | `GET /api/incidents/archived?page=0&size=20` | Now returns `PageResponse<IncidentResponse>`. |
| `GET /api/incidents/filter?...` | `GET /api/incidents?...` | Temporarily retains unpaginated `List<IncidentResponse>`. |

---

## 7. Standard Error Responses (`ApiErrorResponse`)

All error responses share a consistent JSON structure without leaking internal stack traces or database details.

### Example: Request Body Validation Error (`400 Bad Request`)

```json
{
  "timestamp": "2026-04-10T10:15:30.123",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "fieldErrors": {
    "expectedVersion": "Incident version is required",
    "newStatus": "New status is required"
  }
}
```

### Example: Invalid Query Parameter Enum or Type (`400 Bad Request`)

Request: `GET /api/incidents?severity=INVALID`

```json
{
  "timestamp": "2026-04-10T10:16:00.456",
  "status": 400,
  "error": "Bad Request",
  "message": "Invalid value or format for parameter: severity",
  "fieldErrors": {
    "severity": "Please provide a valid value"
  }
}
```

### Example: Invalid Pagination or Sort Parameter (`400 Bad Request`)

Request: `GET /api/incidents?sortBy=unknownField`

```json
{
  "timestamp": "2026-04-10T10:16:15.789",
  "status": 400,
  "error": "Bad Request",
  "message": "Invalid sort field: unknownField",
  "fieldErrors": {}
}
```

### Example: Optimistic Locking Conflict (`409 Conflict`)

Occurs when a client supplies a stale `expectedVersion` on `PUT /api/incidents/{id}`, `PATCH /api/incidents/{id}/status`, `POST /api/incidents/{id}/reopen`, or `PATCH /api/incidents/{id}/assignee`, or when a concurrent database write updates the row first:

```json
{
  "timestamp": "2026-04-10T10:17:00.012",
  "status": 409,
  "error": "Conflict",
  "message": "This incident was modified by another user. Please refresh and try again.",
  "fieldErrors": {}
}
```
