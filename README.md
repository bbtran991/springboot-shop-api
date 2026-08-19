# ShopAPI - Spring Boot REST API

A simple e-commerce backend API built with Java and Spring Boot.

## What this project does

This is a backend REST API that manages products and orders for an online shop.
You can create, read, update, and delete products and orders through HTTP requests.

## Tech Stack

- Java 17
- Spring Boot 4.1
- Spring Data JPA + Hibernate
- JUnit 5 + Mockito (for testing)
- Maven

## How to run

Make sure you have Java 17 and Maven installed, before try this!!!!!

```bash
git clone https://github.com/bbtran991/springboot-shop-api.git
cd springboot-shop-api
./mvnw spring-boot:run
```

The server will start at `http://localhost:8080`

## API Endpoints

### Products

| Method | URL | What it does |
|--------|-----|-------------|
| GET | /api/products | Get all products |
| GET | /api/products/{id} | Get one product |
| POST | /api/products | Create a product |
| PUT | /api/products/{id} | Update a product |
| DELETE | /api/products/{id} | Delete a product |

### Orders

| Method | URL | What it does |
|--------|-----|-------------|
| GET | /api/orders | Get all orders |
| GET | /api/orders/{id} | Get one order |
| GET | /api/orders/user/{userId} | Get orders by customer |
| POST | /api/orders | Create an order |
| PATCH | /api/orders/{id}/status | Update order status |
| DELETE | /api/orders/{id} | Delete an order |

## Example Requests

**Create a product:**
```json
POST /api/products
{
  "name": "Wireless Keyboard",
  "price": 49.99,
  "stockQuantity": 50
}
```

**Create an order:**
```json
POST /api/orders
{
  "customerId": 1,
  "productName": "Wireless Keyboard",
  "quantity": 2,
  "totalPrice": 99.98,
  "status": "PENDING"
}
```

**Update order status:**
```
PATCH /api/orders/1/status
Body: "SHIPPED"
```

## Project Structure

```
src/
├── main/java/com/shopapi/
│   ├── product/
│   │   ├── Product.java
│   │   ├── ProductRepository.java
│   │   ├── ProductService.java
│   │   └── ProductController.java
│   └── order/
│       ├── Order.java
│       ├── OrderRepository.java
│       ├── OrderService.java
│       └── OrderController.java
└── test/
    ├── ProductServiceTest.java
    └── OrderControllerTest.java
```

## Running Tests

```bash
./mvnw test
```

Result: 7 tests, 0 failures

## Notes

- Data is saved to a local H2 file database, so it won't disappear when you restart the server
- Order status can only be updated to SHIPPED or DELIVERED (anything else returns 400)
- The project uses a 3-layer architecture: Controller → Service → Repository
