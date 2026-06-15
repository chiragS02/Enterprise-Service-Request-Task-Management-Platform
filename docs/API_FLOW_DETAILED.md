# API Flow Detailed Reference

This document explains, for every API, the complete runtime path:

1. URL -> Controller method
2. DTO validation (`@Valid` + field constraints)
3. Security/auth path (JWT filter, principal resolution, role checks)
4. Service function behavior (business rules)
5. Repository/DB interaction
6. Transaction + cache behavior
7. Error paths and response behavior
8. Retry behavior

---

## 1) Global Request Pipeline (applies to all APIs)

### 1.1 Security filter chain
- Config: `SecurityConfig.filterChain(...)`
- Rules:
  - `/api/auth/**` and `/actuator/health` are public.
  - All other URLs require authenticated user.
  - Session policy is stateless (`SessionCreationPolicy.STATELESS`).

### 1.2 JWT extraction and principal creation
- Class: `JwtAuthenticationFilter`
- Steps:
  1. Reads `Authorization` header.
  2. If header missing or not `Bearer ...`, request continues without auth context.
  3. If token exists, `JwtService.extractUsername(token)` is called.
  4. `AppUserDetailsService.loadUserByUsername(email)` loads user from `users` table.
  5. `JwtService.isTokenValid(token, userDetails)` checks username match + token expiry.
  6. On valid token, sets `SecurityContextHolder` auth with `AppUserPrincipal`.

### 1.3 Validation layer
- Every controller request body using `@Valid` triggers Jakarta Bean Validation.
- If invalid, `MethodArgumentNotValidException` is thrown.
- `GlobalExceptionHandler.handleValidation(...)` returns HTTP 400 with per-field errors.

### 1.4 Global exception handling
- `BadRequestException` -> 400
- `ResourceNotFoundException` -> 404
- `ForbiddenOperationException` or `AccessDeniedException` -> 403
- Any unhandled exception -> 500

### 1.5 Retry behavior (important)
- There is **no automatic retry mechanism** in this codebase:
  - No Spring Retry annotations/config.
  - No retry loops in services/repositories.
- If DB/network error happens, request fails and client must retry manually.

---

## 2) Auth APIs

## 2.1 `POST /api/auth/signup`

### Controller
- `AuthController.signup(@Valid @RequestBody SignupRequest request)`

### Input validation (`SignupRequest`)
- `name`: `@NotBlank`, `@Size(max = 120)`
- `email`: `@Email`, `@NotBlank`
- `password`: `@NotBlank`, `@Size(min = 8, max = 100)`
- `role`: `@NotNull` (`USER` or `ADMIN`)

### Service flow
- Method: `AuthService.signup(...)` (`@Transactional`)
1. `userRepository.existsByEmail(request.email())`
   - If true -> throws `BadRequestException("Email already registered")`.
2. Creates `User` entity:
   - `name` from payload
   - `email` lower-cased
   - `password` encrypted via `BCryptPasswordEncoder`
   - `role` from payload
3. `userRepository.save(user)` inserts into `users`.
4. Creates `AppUserPrincipal` from saved user.
5. `jwtService.generateToken(principal)` creates JWT with claims:
   - `sub` = email
   - `userId`
   - `role`
   - `iat` + `exp`
6. Returns `AuthResponse`.

### DB effect
- Table: `users`
- Saved columns:
  - `name`, `email`, `password`, `role`
  - `created_at` auto set by `@PrePersist`
- `email` unique index prevents duplicates at DB level too.

### Transaction behavior
- Method is transactional.
- If insert or token generation throws runtime exception, transaction rolls back.

### Retry behavior
- No auto-retry.

---

## 2.2 `POST /api/auth/login`

### Controller
- `AuthController.login(@Valid @RequestBody LoginRequest request)`

### Input validation (`LoginRequest`)
- `email`: `@Email`, `@NotBlank`
- `password`: `@NotBlank`

### Service flow
- Method: `AuthService.login(...)`
1. Calls `authenticationManager.authenticate(...)` with email (lowercase) + raw password.
2. Spring Security uses `DaoAuthenticationProvider`:
   - `AppUserDetailsService.loadUserByUsername(email)` -> `UserRepository.findByEmail`.
   - Compares password using `PasswordEncoder.matches`.
3. On success, obtains `AppUserPrincipal`.
4. Loads user by ID (`userRepository.findById(principal.getId())`) for name.
   - If missing -> `BadRequestException("Authenticated user does not exist")`.
5. Generates JWT via `jwtService.generateToken(principal)`.
6. Returns `AuthResponse`.

### DB effect
- Read-only flow; no insert/update/delete.

### Retry behavior
- No auto-retry.

---

## 3) Service Request APIs

## 3.1 `POST /api/requests`

### Controller
- `ServiceRequestController.create(...)`
- Requires authenticated principal: `@AuthenticationPrincipal AppUserPrincipal principal`

### Input validation (`CreateServiceRequestDto`)
- `title`: `@NotBlank`, `@Size(max = 180)`
- `description`: `@NotBlank`, `@Size(max = 10000)`
- `initialComment`: optional, `@Size(max = 4000)`

### Service flow
- Method: `ServiceRequestService.createRequest(...)`
- Annotations: `@Transactional`, `@CacheEvict(allEntries=true)` for `requestPages`, `requestById`
1. Validates current user exists: `getUserOrThrow(principal.getId())` via `UserRepository.findById`.
2. Creates `ServiceRequest`:
   - `title`, `description` from payload
   - `status = OPEN`
   - `createdBy = current user`
3. Saves request via `serviceRequestRepository.save(request)`.
4. If `initialComment` has text:
   - Creates `Comment` entity linked to request and creator.
   - Saves via `commentRepository.save(comment)`.
5. Builds response with `toResponse(saved)`:
   - Fetches comments using `commentRepository.findByRequestOrderByCreatedAtAsc(...)`.

### DB effect
- Insert into `service_requests`.
- Optional insert into `comments`.
- Auto timestamps:
  - `service_requests.created_at`, `updated_at` via `@PrePersist`
  - `comments.created_at` via `@PrePersist`

### Transaction behavior
- Request + optional initial comment are in same transaction.
- If comment insert fails, request insert is rolled back.

### Cache behavior
- Evicts both list/detail caches fully after create.

### Retry behavior
- No auto-retry.

---

## 3.2 `GET /api/requests?page=&size=&sortBy=&sortOrder=&status=`

### Controller
- `ServiceRequestController.list(...)`

### Query params
- `page` default `0`
- `size` default `10`
- `sortBy` default `createdAt` (`status`, `updatedAt`, or default)
- `sortOrder` default `desc`
- `status` optional enum filter

### Service flow
- Method: `ServiceRequestService.listRequests(...)`
- Annotation: `@Cacheable("requestPages")`
1. Builds `Pageable` from page/size/sort.
2. Builds JPA `Specification`:
   - Adds status predicate when provided.
   - If role is `USER`, adds ownership filter: `createdBy.id = principal.id`.
   - If role is `ADMIN`, no ownership restriction.
3. Executes `serviceRequestRepository.findAll(spec, pageable)`.
4. Maps each entity to `ServiceRequestResponse` using `toResponse(...)`.
   - For each request, loads comments ordered by created time.
5. Returns `PageResponse`.

### DB effect
- Read-only.

### Cache behavior
- Result cached with key containing pagination/sort/filter + user id + role.

### Retry behavior
- No auto-retry.

---

## 3.3 `GET /api/requests/{id}`

### Controller
- `ServiceRequestController.getById(...)`

### Service flow
- Method: `ServiceRequestService.getById(...)`
- Annotation: `@Cacheable("requestById")`
1. Loads request by ID:
   - `serviceRequestRepository.findById(id)`
   - If missing -> `ResourceNotFoundException`
2. `assertAccess(request, principal)`:
   - Admin: allowed.
   - User: only if request.createdBy.id == principal.id.
   - Else -> `ForbiddenOperationException`.
3. Maps to response (`toResponse`) + comments query.

### DB effect
- Read-only.

### Cache behavior
- Cached key includes request id + user id + role.

### Retry behavior
- No auto-retry.

---

## 3.4 `PATCH /api/requests/{id}/assign` (ADMIN only)

### Controller
- `ServiceRequestController.assign(...)`

### Input validation (`AssignRequestDto`)
- `assigneeUserId`: `@NotNull`

### Service flow
- Method: `ServiceRequestService.assignRequest(...)`
- Annotations: `@Transactional`, `@CacheEvict(allEntries=true)`
1. `ensureAdmin(principal)`:
   - If role != ADMIN -> `ForbiddenOperationException`.
2. Load request by id (`getRequestOrThrow`) or 404.
3. Load assignee user by id (`getUserOrThrow`) or 404.
4. Set `request.assignedTo = assignee`.
5. Save request (`serviceRequestRepository.save`).
6. Build response (`toResponse`).

### DB effect
- Update `service_requests.assigned_to`.
- `updated_at` changes via `@PreUpdate`.

### Cache behavior
- Clears both request caches.

### Retry behavior
- No auto-retry.

---

## 3.5 `PATCH /api/requests/{id}/status`

### Controller
- `ServiceRequestController.updateStatus(...)`

### Input validation (`UpdateStatusDto`)
- `status`: `@NotNull` enum (`OPEN`, `IN_PROGRESS`, `COMPLETED`, `REJECTED`)

### Service flow
- Method: `ServiceRequestService.updateStatus(...)`
- Annotations: `@Transactional`, `@CacheEvict(allEntries=true)`
1. Load request by id or 404.
2. If caller is ADMIN:
   - Any status transition is currently allowed by code.
   - Save and return.
3. If caller is USER:
   - Must be owner, else 403.
   - Requested status must be `COMPLETED`, else 403.
   - Current request status must be `IN_PROGRESS`, else 400.
   - Set status to `COMPLETED`, save, return.

### DB effect
- Update `service_requests.status`.
- `updated_at` changes via `@PreUpdate`.

### Cache behavior
- Clears both request caches.

### Retry behavior
- No auto-retry.

---

## 3.6 `POST /api/requests/{id}/comments`

### Controller
- `ServiceRequestController.addComment(...)`

### Input validation (`AddCommentRequest`)
- `commentText`: `@NotBlank`, `@Size(max = 4000)`

### Service flow
- Method: `ServiceRequestService.addComment(...)`
- Annotations: `@Transactional`, `@CacheEvict(allEntries=true)`
1. Load request by id or 404.
2. `assertAccess`:
   - Admin allowed.
   - User only owner allowed.
   - Else 403.
3. Load creator user from principal id or 404.
4. Create and save `Comment`.
5. Return `CommentResponse`.

### DB effect
- Insert into `comments`.
- `created_at` auto via `@PrePersist`.

### Cache behavior
- Clears list/detail caches because request details include comments.

### Retry behavior
- No auto-retry.

---

## 4) Repository Layer Details

## 4.1 `UserRepository`
- `existsByEmail(String email)` -> used in signup duplicate check.
- `findByEmail(String email)` -> used by login auth/user details service.
- `findById(Long id)` (inherited) -> used in many service checks.

## 4.2 `ServiceRequestRepository`
- `findById(Long id)` for detail/update paths.
- `save(ServiceRequest)` for create/update/assign/status update.
- `findAll(Specification, Pageable)` for paginated filtering.

## 4.3 `CommentRepository`
- `save(Comment)` for comment insert.
- `findByRequestOrderByCreatedAtAsc(...)` for response mapping.

---

## 5) Database Lifecycle Behaviors

### User entity
- `@PrePersist` sets `created_at`.
- Unique index on `email`.

### ServiceRequest entity
- `@PrePersist`: sets both `created_at` and `updated_at`.
- `@PreUpdate`: updates `updated_at`.
- Indexes on `status` and `created_at`.

### Comment entity
- `@PrePersist`: sets `created_at`.

---

## 6) Response/Error Contract Summary

### Success
- Auth endpoints return `AuthResponse`.
- Request endpoints return `ServiceRequestResponse`, `CommentResponse`, or `PageResponse`.

### Error shape
- Always handled by `GlobalExceptionHandler` for known exception classes.
- Format includes:
  - `timestamp`
  - `status`
  - `error`
  - `message`
  - `path`
  - `fieldErrors` (validation only)

---

## 7) "Where does payload go?" Summary

For any `@RequestBody` API:
1. JSON body enters Spring MVC.
2. Converted to DTO record object.
3. Bean Validation constraints run.
4. Controller method receives DTO.
5. Controller calls service method.
6. Service applies business checks.
7. Service creates/updates entities.
8. Repository executes SQL via Hibernate/JPA.
9. DB writes/reads rows.
10. Service maps entity -> response DTO.
11. Controller returns HTTP response.

If validation/business/security fails, flow short-circuits into exception handler and returns error JSON.
