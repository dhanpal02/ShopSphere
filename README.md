# ShopSphere

<p align="center"><strong>A production-inspired, containerized e-commerce backend built with Java 17 and Spring Boot.</strong></p>

<p align="center">
  <a href="https://github.com/dhanpal02/ShopSphere/actions/workflows/ci.yml"><img src="https://github.com/dhanpal02/ShopSphere/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI build and tests"></a>
  <img src="https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white" alt="Java 17">
  <img src="https://img.shields.io/badge/Spring_Boot-3.5.15-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 3.5.15">
  <img src="https://img.shields.io/badge/Docker_Compose-enabled-2496ED?logo=docker&logoColor=white" alt="Docker Compose">
  <img src="https://img.shields.io/badge/MySQL-8.4-4479A1?logo=mysql&logoColor=white" alt="MySQL 8.4">
  <img src="https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white" alt="Redis 7">
  <img src="https://img.shields.io/badge/Prometheus_and_Grafana-monitoring-E6522C?logo=prometheus&logoColor=white" alt="Prometheus and Grafana">
</p>

<p align="center"><img src="docs/assets/shopsphere-social-preview.png" alt="ShopSphere e-commerce backend architecture and technology overview" width="100%"></p>

<p align="center"><a href="#getting-started">Quick start</a> · <a href="#architecture">Architecture</a> · <a href="#concurrency-testing">Concurrency tests</a> · <a href="#monitoring-with-prometheus-and-grafana">Monitoring</a></p>

ShopSphere provides REST APIs for user authentication, product management, order placement, inventory management, and simulated payment processing. It demonstrates backend engineering practices including concurrency control, transaction management, security, caching, observability, and containerization. This repository focuses on backend development and does not include a storefront frontend.

Swagger UI provides an interactive interface for exploring and testing the APIs.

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
- Docker Compose stack with the application, MySQL, Redis, Prometheus, and Grafana.
- Automated concurrency tests proving that exactly five of 30 buyers can reserve five available items.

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

The diagram shows how requests, persistence, caching, and metrics flow through the Docker Compose stack.

```mermaid
flowchart LR
    client["Client / Swagger UI<br/>HTTP :8080"]

    subgraph compose["Docker Compose network"]
        subgraph app["ShopSphere Spring Boot container"]
            security["Spring Security<br/>JWT authentication"]
            controllers["REST controllers"]
            services["Service layer<br/>business rules + transactions"]
            repositories["Spring Data JPA repositories"]
            actuator["Actuator metrics<br/>management :8081"]
            security --> controllers --> services --> repositories
        end

        mysql[("MySQL 8.4<br/>persistent data")]
        redis[("Redis 7<br/>product cache")]
        prometheus["Prometheus<br/>scrapes metrics"]
        grafana["Grafana<br/>ShopSphere dashboard"]

        repositories -->|"JPA queries"| mysql
        services <-->|"cache reads / invalidation"| redis
        actuator -->|"/actuator/prometheus"| prometheus --> grafana
    end

    client -->|"REST API"| security
```

Spring Security validates JWTs before controller requests reach the service layer. Services manage application workflows and database transactions; repositories persist data in MySQL. Redis caches product responses. Prometheus scrapes Actuator metrics, and Grafana visualizes those metrics.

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

### Monitoring demo snapshot

The screenshots below show a real local Docker Compose run of the ShopSphere APIs. The demo created a dedicated monitoring user, completed one successful payment, simulated one failed payment, cancelled one order, and made 72 product reads. The charts use metrics scraped from that running application; this is sample activity for demonstration, not production traffic.

**Grafana dashboard:**

![ShopSphere Grafana dashboard showing request rate, p95 latency, 5xx responses, and JVM heap](docs/screenshots/grafana-overview-live-run.png)

**Prometheus scrape target:**

![Prometheus showing the ShopSphere application target as UP](docs/screenshots/prometheus-targets-live-run.png)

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

GitHub Actions runs the Maven verification suite on pushes to `main` and pull requests targeting `main`. The CI badge above reflects the latest workflow result.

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
