
# Flash Sale Concurrency Experiment

## Objective

Prevent inventory overselling when 100 concurrent customers
attempt to purchase a product with only 3 available units.

## Technical Approach

- Java ExecutorService
- CountDownLatch
- Spring @Transactional
- PostgreSQL pessimistic row-level locking
- HikariCP connection pooling
- JUnit 5
- Testcontainers

## Environment

- Java 21
- Spring Boot 4.1.0
- PostgreSQL 17.12
- Testcontainers 2.0.5
- Docker Desktop
- PostgreSQL READ_COMMITTED isolation

## Test Scenario

- Concurrent workers: 100
- Initial stock: 3
- Quantity per purchase: 1

## Results

| Run | Attempts | Success | Rejected | Oversold | Batch Time |
|---|---:|---:|---:|---:|---:|
| Integration suite | 100 | 3 | 97 | 0 | 156.23 ms |
| Full regression | 100 | 3 | 97 | 0 | 156.20 ms |
| Independent 1 | 100 | 3 | 97 | 0 | 412.33 ms |
| Independent 2 | 100 | 3 | 97 | 0 | 394.27 ms |
| Independent 3 | 100 | 3 | 97 | 0 | 493.50 ms |

## Independent Run Summary

- Total purchase attempts: 300
- Successful purchases: 9
- Controlled rejections: 291
- Oversold units: 0
- Unexpected exceptions: 0
- Mean batch execution time: 433.37 ms

## Automated Tests

- Total tests: 102
- PostgreSQL integration tests: 14
- Failures: 0
- Errors: 0
- Skipped: 0

## Conclusion

Pessimistic row-level locking and transactional checkout
preserved inventory consistency in all observed concurrency
test runs.

## Limitations

- Tests invoke the service layer directly.
- Batch execution time is not HTTP response latency.
- Results are from a local test environment.
- No unprotected baseline comparison has been performed yet.
- Sustained throughput and p95/p99 latency are not measured.

## Unprotected Baseline Experiment

The baseline experiment demonstrates a deterministic
lost-update race condition using two concurrent
transactions without explicit row locking.

| Metric | Unprotected | Pessimistic Locking |
|---|---:|---:|
| Concurrent workers | 2 | 2 |
| Initial stock | 1 | 1 |
| Accepted claims/purchases | 2 | 1 |
| Remaining stock | 0 | 0 |
| Logical overselling | 1 | 0 |

The experiment demonstrates that non-negative stock
alone does not guarantee inventory consistency.

The baseline simulates inventory claims rather than
complete checkout operations and is not a performance
benchmark.

## Updated Test Suite

- Total automated tests: 103
- PostgreSQL integration tests: 15
- Failures: 0
- Errors: 0
- Skipped: 0


## End-to-End HTTP Concurrency Experiment

### Objective

Validate inventory consistency through the complete
HTTP checkout pipeline under concurrent requests.

### Technical Approach

- Java HttpClient
- ExecutorService
- CountDownLatch
- Spring Boot RANDOM_PORT integration testing
- PostgreSQL Testcontainers
- Spring transactional checkout
- Pessimistic row-level locking

### Workload

- Concurrent HTTP requests: 100
- Initial inventory: 3 units
- Quantity per request: 1
- Endpoint: POST /api/orders

### Correctness Results

| Metric | Result |
|---|---:|
| HTTP 201 Created | 3 |
| HTTP 409 Insufficient Stock | 97 |
| HTTP 5xx errors | 0 |
| Unexpected responses | 0 |
| Persisted orders | 3 |
| Sold quantity | 3 |
| Remaining inventory | 0 |
| Oversold units | 0 |
| Accounted inventory | 3 |

### Performance Results

| Metric | Result |
|---|---:|
| Batch execution time | 1381.88 ms |
| Mean HTTP latency | 1359.93 ms |
| p50 latency | 1358.39 ms |
| p95 latency | 1373.39 ms |
| p99 latency | 1377.98 ms |
| Batch throughput | 72.37 requests/sec |

### Automated Test Results

- Total tests: 104
- Failures: 0
- Errors: 0
- Skipped: 0
- Build time: 22.973 seconds

### Conclusion

The application maintained inventory consistency
under 100 concurrent HTTP purchase requests.

Exactly three orders were persisted, while the
remaining 97 requests received controlled
out-of-stock responses.

No overselling or unexpected HTTP responses
were observed.

### Limitations

- Local development and testing environment.
- Short burst workload rather than sustained traffic.
- Results may include JVM and HTTP warm-up overhead.
- Latency includes successful and rejected requests.
- No production scalability claims are made.
- Performance comparison with atomic SQL updates
  has not yet been conducted.
