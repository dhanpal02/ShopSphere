# ShopSphere

ShopSphere is a containerized e-commerce backend application built using Java and Spring Boot. It provides REST APIs for user authentication, product management, order placement, inventory management, and simulated payment processing.

The application focuses on backend engineering concepts such as concurrency control, transaction management, data consistency, security, caching, and containerization.

Swagger UI provides an interactive interface for exploring and testing the APIs. This repository focuses on backend development and does not include a frontend storefront.

## Features

- User registration and authentication using Spring Security and JWT.
- Role-based access control (USER and ADMIN).
- Secure password storage using BCrypt.
- Product management with search and pagination.
- Order placement and inventory management.
- Simulated payment processing with payment status tracking.
- Pessimistic database locking to prevent overselling and to serialize order cancellation with payment initiation.
- Automatic inventory restoration on payment failure.
- Redis-based product caching with cache invalidation.
- Application metrics collected by Prometheus and visualized in Grafana.
- Order ownership validation and resource-level authorization.
- Request validation and centralized exception handling.
- Swagger/OpenAPI documentation.
- Dockerized application with MySQL and Redis.
- Automated testing for concurrent order placement.

## Tech Stack

| Technology | Purpose |
|---|---|
| Java 17 | Programming language |
| Spring Boot | Backend application framework |
| Spring Security | Authentication and authorization |
| JWT | Stateless authentication |
| BCrypt | Password hashing |
| Spring Data JPA & Hibernate | Database access and ORM |
| MySQL | Persistent data storage |
| Redis | Product caching |
| Maven | Build and dependency management |
| Docker | Application containerization |
| Docker Compose | Multi-container management |
| Spring Boot Actuator & Micrometer | Health and application metrics |
| Prometheus | Metrics collection and time-series storage |
| Grafana | Metrics dashboards and visualization |
| JUnit & H2 | Automated testing |
| Swagger/OpenAPI | API documentation and testing |

## Architecture

ShopSphere follows a layered architecture with separation of responsibilities.

- **Controller Layer:** Handles HTTP requests and responses.
- **Service Layer:** Implements business logic, transaction management, and application workflows.
- **Repository Layer:** Handles database operations using Spring Data JPA.
- **Entity Layer:** Represents persistent database entities.
- **DTO Layer:** Defines API request and response contracts.
- **Security Layer:** Handles JWT authentication and role-based authorization.
- **Exception Handling Layer:** Provides consistent error responses across APIs.

MySQL provides persistent storage, while Redis caches product data to reduce repeated database queries. Docker Compose manages the application and its infrastructure dependencies.

## Key Engineering Decisions

### Concurrency Control

Concurrent order requests can result in overselling when multiple users attempt to purchase the same product simultaneously.

ShopSphere uses pessimistic database locking to synchronize inventory updates and prevent multiple transactions from purchasing the same available stock.

### Transaction Management

Database transactions maintain consistency between order creation and inventory updates. If an operation fails during order placement, the transaction can be rolled back to prevent partial updates.

### Payment Processing

The application implements a simulated payment workflow with payment status tracking. When a payment fails, the reserved inventory is restored.

Order and payment operations are designed to maintain consistent application state and prevent multiple payment records for the same order.

### Redis Caching

Frequently accessed product data is cached in Redis to reduce unnecessary database queries.

Relevant cache entries are invalidated when product or inventory data changes to minimize stale responses.

### Authentication and Authorization

Spring Security and JWT provide stateless authentication.

- Passwords are hashed using BCrypt.
- Administrators can create, update, and delete products.
- Users can place orders and access their own order information.
- Protected endpoints require a valid JWT.

### Containerization

The application uses a multi-stage Docker build to package the Spring Boot application and create a runtime image.

Docker Compose runs these separate services:

- ShopSphere Spring Boot application
- MySQL database
- Redis cache
- Prometheus metrics collector
- Grafana dashboard

The services communicate through a private Compose network, eliminating the need to install and configure application dependencies individually.

## Getting Started

### Prerequisites

- Docker Desktop installed and running.
- Git, if cloning the repository.

Java, Maven, MySQL, and Redis do not need to be installed locally when running the application using Docker Compose.

### 1. Clone the Repository

```bash
git clone https://github.com/dhanpal02/ShopSphere.git
cd ShopSphere
```

### 2. Configure Environment Variables

In PowerShell, create a local environment file from the provided example:

```powershell
Copy-Item .env.example .env
```

For Linux or macOS:

```bash
cp .env.example .env
```

The `.env` file contains development-only database credentials and a JWT signing secret.

- `.env.example` contains sample configuration values and is safe to commit.
- `.env` is ignored by Git and should never be committed.
- Replace sample credentials with secure values before deploying to a public environment.

### 3. Build and Start the Application

```bash
docker compose up --build
```

The first build may take a few minutes because Docker downloads the required base images and Maven dependencies.

Docker Compose builds the application image and starts ShopSphere, MySQL, Redis, Prometheus, and Grafana.

### 4. Access the Application

Once Spring Boot has started, open Swagger UI:

**http://localhost:8080/swagger-ui/index.html**

Swagger UI allows users to explore and execute the available REST APIs.

## Monitoring with Prometheus and Grafana

The app publishes Spring Boot Actuator metrics on its internal management port `8081`. Prometheus scrapes `app:8081/actuator/prometheus` every 15 seconds. That management port is not published on the host, so the metrics endpoint is reachable by the monitoring containers but not directly through a browser.

Open these local-only dashboards after the containers have started:

- Grafana: <http://localhost:3000> — sign in with `GRAFANA_ADMIN_USER` and `GRAFANA_ADMIN_PASSWORD` from `.env`. For a new local setup copied from `.env.example`, the sample login is `admin` / `shopsphere_grafana_dev_password`.
- Prometheus: <http://localhost:9090> — open **Status → Targets** and confirm the `shopsphere` target is **UP**.

Grafana is provisioned with a Prometheus data source and a ShopSphere Overview dashboard containing request rate, 95th-percentile request latency, HTTP 5xx rate, and JVM heap usage. Make a few API requests and wait at least one scrape interval for graphs to populate. The starter Grafana password is for local learning only; change it before sharing or deploying this stack.

Prometheus keeps up to seven days of local metrics. Both monitoring services use named volumes, so their data persists when containers are stopped. `docker compose down -v` also deletes those metrics and Grafana's saved data, in addition to the MySQL data.

## API Overview

| Resource | Functionality |
|---|---|
| Authentication | User login and JWT generation |
| Users | User registration and user-related operations |
| Products | Product browsing, search, pagination, and management |
| Orders | Order placement and order retrieval |
| Payments | Simulated payment processing and status tracking |

Public product browsing is available at:

```http
GET /api/products
```

Authentication and registration endpoints are available under `/api/auth` and `/api/users`.

Most order and payment operations require authentication. Product creation, update, and deletion require administrator privileges.

Refer to Swagger UI for the complete list of endpoints, request bodies, and response formats.

## Docker Compose Management

### Check Service Status

```bash
docker compose ps
```

### View Application Logs

```bash
docker compose logs -f app
```

### Run Containers in the Background

```bash
docker compose up -d
```

### Stop and Remove Containers

```bash
docker compose down
```

The named `mysql-data`, `prometheus-data`, and `grafana-data` volumes preserve database and monitoring data even when containers are removed.

To remove the containers and associated database data:

```bash
docker compose down -v
```

**Warning:** This command permanently deletes the MySQL data, Prometheus metrics, and Grafana's saved data.

## Environment Configuration

Docker Compose reads the `.env` file and injects the required environment variables into the respective containers.

For example:

1. Compose reads `MYSQL_PASSWORD` from `.env`.
2. The password is passed to the MySQL container to initialize its application user.
3. The same password is passed to the Spring Boot container as `SPRING_DATASOURCE_PASSWORD`.
4. Spring Boot connects to MySQL using the Compose service name `mysql`.
5. Redis is accessed using the Compose service name `redis`.

These configurations are supplied at runtime and are not baked into the application image.

The local `src/main/resources/application.properties` file is ignored by Git and excluded from the Docker build context. Docker Compose supplies the required application configuration through environment variables.

Production secrets should be managed using the hosting platform's secret management or secure environment variable injection mechanism.

**Note:** Changing MySQL credentials in `.env` after the database has been initialized does not automatically update the credentials stored in the existing MySQL database.

## Rebuilding After Changes

After modifying Java source code, dependencies, resources, or the Dockerfile:

```bash
docker compose up --build
```

Docker may reuse unchanged build layers to reduce build time.

After modifying environment variables or Compose configuration:

```bash
docker compose up --force-recreate
```

If no changes have been made:

```bash
docker compose up
```

## Testing

With Java 17 available locally, tests can be executed using the Maven Wrapper.

Windows:

```powershell
.\mvnw.cmd test
```

Linux or macOS:

```bash
./mvnw test
```

The tests use an in-memory H2 database, eliminating the need for a locally running MySQL instance.

### Concurrency Testing

`OrderServiceConcurrencyTest` simulates 30 buyers submitting orders concurrently for five available units.

The test verifies that exactly five orders succeed, the other 25 requests are rejected for insufficient stock, and the final stock is zero. `ProductRepositoryConcurrencyTest` checks the same 30-attempt contention directly against the conditional repository update.

`OrderCancellationConcurrencyTest` checks that two simultaneous cancellation requests restore reserved stock only once. It also races cancellation against payment initiation and verifies that only one order-state transition succeeds: a cancelled order has its stock restored and no payment, while a payment-pending order retains its reservation and has one pending payment.

Run just the concurrency checks with:

```powershell
.\mvnw.cmd "-Dtest=OrderServiceConcurrencyTest,ProductRepositoryConcurrencyTest,OrderCancellationConcurrencyTest" test
```

The automated tests use H2, an in-memory database. They verify the repository and service behavior, but production database lock semantics should also be checked against MySQL.


## Main Project Files

| File | Description |
|---|---|
| `src/main/java/` | Application source code |
| `src/test/java/` | Automated tests |
| `pom.xml` | Maven dependencies and build configuration |
| `Dockerfile` | Multi-stage application image build |
| `compose.yaml` | Multi-container service configuration |
| `.dockerignore` | Excludes unnecessary and sensitive files from the Docker build context |
| `.gitignore` | Excludes local configuration, secrets, and generated files from Git |
| `.env.example` | Sample environment configuration |
| `README.md` | Project documentation |

## Security Considerations

- Passwords are stored using BCrypt hashing.
- Protected endpoints require JWT authentication.
- Role-based authorization restricts administrative operations.
- Order ownership checks restrict unauthorized resource access.
- Sensitive credentials are excluded from version control and Docker images.
- MySQL and Redis are intended for internal service communication rather than public exposure.
- Production deployments should use HTTPS and secure credentials.

## Project Objective

ShopSphere was developed to demonstrate practical backend engineering concepts beyond basic CRUD operations, including:

- REST API design
- Layered application architecture
- Authentication and authorization
- Database transactions and concurrency control
- Inventory and payment consistency
- Distributed caching and cache invalidation
- Containerization and environment-based configuration
- Automated testing

The project brings these concepts together in a functional e-commerce backend application.
