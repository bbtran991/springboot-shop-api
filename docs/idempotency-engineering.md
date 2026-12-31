
# ShopAPI Idempotency Engineering

## Problem Statement

Network failures and client retries can cause duplicate
orders even when inventory concurrency is handled correctly.

Pessimistic locking and atomic inventory updates prevent
overselling but do not prevent repeated purchase requests.

## Solution

Implemented PostgreSQL-backed transactional idempotency.

The implementation uses:

- Idempotency-Key HTTP header
- SHA-256 request fingerprinting
- Composite primary key
- Atomic key reservation
- INSERT ON CONFLICT DO NOTHING
- Transactional order processing
- Persistent response snapshots
- Centralized exception handling

## API Behavior

| Scenario | Result |
|---|---|
| Request without key | Existing checkout behavior |
| New key | Create order |
| Same key and payload | Replay original response |
| Same key, different payload | HTTP 409 Conflict |
| Invalid key | HTTP 400 Bad Request |
| Failed checkout | Roll back key and checkout |

## Transaction Design

The following operations execute within the same
database transaction:

1. Reserve the idempotency key.
2. Deduct inventory.
3. Persist order and order items.
4. Store the completed response.
5. Commit the transaction.

A failed transaction rolls back its key reservation
and checkout operations.

## Service-Level Concurrency Test

| Metric | Result |
|---|---:|
| Concurrent attempts | 20 |
| Successful responses | 20 |
| Persisted orders | 1 |
| Duplicate orders | 0 |
| Initial stock | 10 |
| Remaining stock | 9 |

## HTTP-Level Concurrency Test

Environment:

- Spring Boot embedded HTTP server
- PostgreSQL 17 with Testcontainers
- Java HttpClient
- ExecutorService and CountDownLatch
- Atomic inventory strategy

| Metric | Result |
|---|---:|
| Concurrent HTTP requests | 100 |
| HTTP 201 responses | 100 |
| Unique order IDs | 1 |
| Response replays | 99 |
| Initial stock | 150 |
| Persisted orders | 1 |
| Sold quantity | 1 |
| Remaining stock | 149 |
| Completed idempotency records | 1 |
| Duplicate orders | 0 |

## Regression Testing

- Total automated tests: 129
- Failures: 0
- Errors: 0
- Skipped: 0

## Limitations

- Idempotency keys are optional.
- Key expiration and cleanup are not implemented.
- Customer identity is not authenticated.
- Server restart replay has not been explicitly tested.
- HTTP conflict handling uses mocked controller tests;
  service-level conflicts use PostgreSQL integration tests.
- Concurrent testing was performed locally.
- Production-scale guarantees have not been established.

## Conclusion

The tested implementation prevents duplicate order
creation during concurrent retries with the same
customer, idempotency key, and request payload.


