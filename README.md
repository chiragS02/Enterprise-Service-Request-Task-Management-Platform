# Service Request & Task Management Platform

Backend API for a simplified internal ticketing platform (Jira + service requests).

## Tech Stack
- Java 17
- Spring Boot 3
- Spring Security + JWT
- Spring Data JPA (Hibernate)
- PostgreSQL
- In-memory caching (Spring Cache)
- JUnit 5 + Mockito + MockMvc
- Maven

## Core Features
- JWT auth with roles: `USER`, `ADMIN`
- Service request lifecycle: `OPEN`, `IN_PROGRESS`, `COMPLETED`, `REJECTED`
- Role-based access control:
  - User: create own requests, list own requests, add comments, limited status update
  - Admin: list all requests, assign requests, update any status
- Pagination, sorting, and status filtering
- Centralized API error handling
- Cache for request list and request-by-id, with eviction on mutations
- Transactional request creation with optional initial comment

## Architecture
```text
Controller -> Service -> Repository -> Database
```

```mermaid
flowchart TD
    C[Controller Layer] --> S[Service Layer]
    S --> R[Repository Layer]
    R --> D[(PostgreSQL)]
```

## Database Schema

### `users`
- `id` (PK)
- `name`
- `email` (unique, indexed)
- `password`
- `role`
- `created_at`

### `service_requests`
- `id` (PK)
- `title`
- `description`
- `status` (indexed)
- `created_by` (FK -> `users.id`)
- `assigned_to` (FK -> `users.id`)
- `created_at` (indexed)
- `updated_at`

### `comments`
- `id` (PK)
- `request_id` (FK -> `service_requests.id`)
- `comment_text`
- `created_by` (FK -> `users.id`)
- `created_at`

## API Documentation

Base path: `/api`

### Auth
- `POST /auth/signup`
- `POST /auth/login`

### Service Requests
- `POST /requests` - create request
- `GET /requests?page=0&size=10&sortBy=createdAt&sortOrder=desc&status=OPEN`
  - Admin sees all
  - User sees own
- `GET /requests/{id}` - fetch request details
- `PATCH /requests/{id}/status` - user/admin status update
- `PATCH /requests/{id}/assign` - admin only
- `POST /requests/{id}/comments` - add comment

## Authorization Rules
- JWT bearer token required for all endpoints except `/api/auth/**`
- Users can only access their own requests
- Users can only update status to `COMPLETED` and only from `IN_PROGRESS`
- Admin can assign requests and set any status

## Transaction Boundary Example
`createRequest()` is transactional:
- save request
- save optional initial comment
- if comment save fails, whole transaction rolls back

## Error Response Format
```json
{
  "timestamp": "2026-02-28T19:00:00",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/requests",
  "fieldErrors": {
    "title": "must not be blank"
  }
}
```

## Caching Strategy
- `requestPages` cache: paginated list results by query + user context
- `requestById` cache: request detail by id + user context
- On create/update/assign/comment: evict both caches (`allEntries = true`)

## Running Locally

1. Configure environment variables:
   - `DB_URL` (default: `jdbc:postgresql://localhost:5432/service_request_platform`)
   - `DB_USERNAME` (default: `postgres`)
   - `DB_PASSWORD` (default: `postgres`)
   - `JWT_SECRET` (must be at least 32 bytes)
   - `JWT_EXPIRATION_MINUTES` (default: `120`)
   - Optional admin bootstrap:
     - `BOOTSTRAP_ADMIN_EMAIL`
     - `BOOTSTRAP_ADMIN_PASSWORD`
     - `BOOTSTRAP_ADMIN_NAME` (default: `System Admin`)
2. Start app:
   - `./mvnw spring-boot:run`
3. Default port:
   - `8080` (override via `server.port`)

## Testing
- Run all tests:
  - `./mvnw test`
- Implemented tests:
  - Unit: `AuthServiceTest`
  - Unit: `ServiceRequestServiceTest`
  - Integration: signup API via `MockMvc`

## Deployment (Render / Railway / EC2)

Set environment variables in your platform:
- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`
- `JWT_SECRET`
- `JWT_EXPIRATION_MINUTES`
- Optional: `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`, `BOOTSTRAP_ADMIN_NAME`

Build command:
- `./mvnw clean package`

Start command:
- `java -jar target/service-request-platform-0.0.1-SNAPSHOT.jar`

## Current Deployment URL
- Pending deployment (needs your platform choice and credentials).
