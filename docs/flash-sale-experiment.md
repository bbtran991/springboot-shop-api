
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