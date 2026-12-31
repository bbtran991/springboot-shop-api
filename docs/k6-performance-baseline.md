
# ShopAPI k6 Performance Baseline

## Inventory Strategy

PostgreSQL pessimistic row-level locking
with Spring transactional checkout.

## Flash Sale Workload

| Metric | Result |
|---|---:|
| Virtual users | 100 |
| Initial inventory | 3 |
| Successful purchases | 3 |
| Stock rejections | 97 |
| Unexpected failures | 0 |
| Oversold units | 0 |
| Mean HTTP latency | 80.90 ms |
| p95 HTTP latency | 123.10 ms |
| p99 HTTP latency | 125.13 ms |
| Request rate | 686.83 req/s |

## Successful Checkout Workload

| VUs | Initial Stock | Persisted Orders | Failed Attempts | Failure Rate | Oversold |
|---:|---:|---:|---:|---:|---:|
| 500 | 500 | 271 | 229 | 45.8% | 0 |
| 1000 | 1000 | 140 | 860 | 86.0% | 0 |
| 1000 | 1000 | 134 | 866 | 86.6% | 0 |

## Observed Failure

TCP connection refused at 127.0.0.1:8080
during high-concurrency checkout bursts.

## Findings

- Inventory consistency was preserved.
- No overselling was observed in the recorded runs.
- High-concurrency request processing failed.
- HTTP 5xx metrics alone did not capture TCP failures.
- The underlying cause requires further investigation.

## Limitations

- Local Windows development environment.
- Short burst workloads.
- Client and server share machine resources.
- TCP failures distort aggregate latency and request rate.
- Results do not represent sustained production traffic.


## Burst Traffic Isolation

### Objective

Determine whether connection failures are associated
with concentrated connection bursts independently
of database operations.

### Endpoint

GET /diagnostic.txt

### Results

| Requests | Stagger | Success | Failed | Successful p95 |
|---:|---:|---:|---:|---:|
| 500 | 0 ms | 252 | 248 | 151.10 ms |
| 500 | 500 ms | 500 | 0 | 2.06 ms |
| 1000 | 1000 ms | 1000 | 0 | 110.55 ms |
| 1000 | 2000 ms | 1000 | 0 | 2.10 ms |

### Findings

- Immediate connection bursts reproduced network failures.
- Distributing request start times eliminated observed
  HTTP failures in three controlled experiments.
- Connection failures occurred on a static endpoint
  without database access.
- Database locking alone cannot explain the failures.
- The exact operating system or server-level cause
  remains unconfirmed.

### Limitations

- Local Windows environment.
- Single observed run per stagger configuration.
- Distributed bursts are not equivalent to simultaneous
  HTTP requests.
- These results measure static GET requests, not checkout.
- Sustained throughput has not yet been established.


## Controlled Checkout Benchmark

### Inventory Strategy

PostgreSQL pessimistic row-level locking with
Spring Boot transactional checkout.

### Benchmark Configuration

- Load generator: Grafana k6
- Executor: per-vu-iterations
- Iterations per VU: 1
- Stagger window: 2000 ms
- Environment: Local Windows
- Hibernate SQL logging: Disabled
- Tomcat accept-count: 1000

### Correctness Results

| Requests | Stock | Success | Rejected | HTTP Failures | Oversold |
|---:|---:|---:|---:|---:|---:|
| 500 | 500 | 500 | 0 | 0 | 0 |
| 1000 | 1000 | 1000 | 0 | 0 | 0 |
| 1000 | 3 | 3 | 997 | 0 | 0 |

### Performance Results

| Workload | Mean (ms) | p95 (ms) | p99 (ms) | Requests/sec |
|---|---:|---:|---:|---:|
| 500 Checkout | 507.20 | 857.87 | 882.20 | 172.62 |
| 1000 Checkout | 1590 | 2820 | 2920 | 202.05 |
| 1000 Flash Sale | 3.62 | 9.37 | 18.66 | 497.71 |

### Findings

- All controlled checkout benchmarks passed.
- No HTTP failures or overselling were observed.
- Exactly 1000 orders were persisted when
  sufficient inventory was available.
- The flash sale workload correctly allocated
  three available units across 1000 requests.
- Successful checkout latency increased
  substantially at higher load.
- These results provide an initial baseline
  for comparing alternative inventory strategies.

### Limitations

- Requests were staggered over two seconds.
- This workload is not equivalent to 1000
  simultaneous HTTP requests.
- The exact cause of immediate-burst TCP
  connection failures remains unconfirmed.
- Results represent short local benchmarks,
  not sustained production throughput.
- Additional repeated runs are required
  before making optimization claims.


## Preliminary Inventory Strategy Comparison

Environment: Local Windows, PostgreSQL, Grafana k6
Stagger window: 2000 ms

| Workload | Strategy | p95 (ms) | Requests/sec | Oversold |
|---|---|---:|---:|---:|
| 500 / 500 | Pessimistic | 1020 | 163.86 | 0 |
| 500 / 500 | Atomic | 1030 | 161.74 | 0 |
| 1000 / 1000 | Pessimistic | 3930 | 163.31 | 0 |
| 1000 / 1000 | Atomic | 4970 | 139.21 | 0 |
| 1000 / 3 | Pessimistic | 10.07 | 497.86 | 0 |
| 1000 / 3 | Atomic | 25.82 | 496.66 | 0 |

### Findings

- Both inventory strategies preserved inventory consistency.
- No overselling was observed.
- The current atomic implementation did not demonstrate
  a performance advantage in the preliminary comparison.
- Additional database reads and entity synchronization
  are potential sources of overhead.

### Next Optimization

Investigate SQL statement counts and PostgreSQL
UPDATE ... RETURNING to reduce database round trips.

### Limitations

- Short local benchmarks with staggered requests.
- Atomic 500/500 values are medians of three runs.
- Other values represent individual runs.
- Runtime variability and database contention require
  further investigation.
- No definitive performance superiority established.


## Atomic SQL Query Optimization

### Problem

The original atomic inventory implementation executed
an additional SELECT statement by refreshing a product
immediately after loading it from PostgreSQL.

### Solution

Implemented conditional entity synchronization using:

- EntityManager.getReference()
- Hibernate.isInitialized()
- Hibernate.initialize()
- EntityManager.refresh() only when necessary

### Measured Results

| Metric | Before | After | Reduction |
|---|---:|---:|---:|
| Inventory SQL statements | 3 | 2 | 33.33% |
| Product SELECT statements | 2 | 1 | 50% |
| Single-item checkout SQL statements | 5 | 4 | 20% |

### Correctness Validation

- 119 automated tests passed.
- Zero test failures, errors, or skipped tests.
- Transaction rollback behavior preserved.
- Multi-item checkout behavior preserved.
- Persistence context synchronization preserved.
- Historical product price snapshots preserved.

### Measurement Method

The before-and-after SQL traces were collected using
the same PostgreSQL integration test:

AtomicCheckoutIntegrationTest
#singleItemCheckout_deductsStockExactlyOnce

Hibernate SQL logging was enabled to inspect statements
executed during successful single-item checkout.

### Limitations

The measured reduction applies to Hibernate SQL
statements in the tested checkout scenario.

End-to-end latency and throughput improvements have
not yet been verified through post-optimization
load testing.
