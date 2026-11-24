# ShopSphere

ShopSphere is a Spring Boot REST API for users, products, orders, and simulated payments. It uses MySQL for persistent data and Redis for product caching. Swagger UI provides an interactive way to try the API; this repository does not include a browser-based storefront.

## Run with Docker Compose

### Requirements

- Docker Desktop installed and running
- Git, if you are cloning the project

You do not need to install Java, Maven, MySQL, or Redis to run the Compose setup. The Docker build uses Java and Maven to package the application, while Compose runs the app, MySQL, and Redis in separate containers.

### First run

In PowerShell, open a terminal in the project folder and create your local environment file from the example:

```powershell
Copy-Item .env.example .env
```

This is a one-time setup. `.env` contains development-only database passwords and a JWT signing secret. It is ignored by Git. `.env.example` is safe to commit and contains sample values; replace them with your own local values if you want.

Start the services and build the app image:

```powershell
docker compose up --build
```

The first build can take a while because Docker downloads its base images and Maven dependencies. When Spring Boot reports that it has started, open this URL in a browser:

<http://localhost:8080/swagger-ui/index.html>

Swagger lets you inspect and call the API. Public product browsing is available at `GET /api/products`. Login and registration are available under `/api/auth` and `/api/users`; most order and payment operations require a JWT. Product creation, update, and deletion require an administrator role.

To see service status in another terminal:

```powershell
docker compose ps
```

To follow the app logs:

```powershell
docker compose logs -f app
```

Stop the foreground Compose process with `Ctrl+C`. You can also stop and remove the containers with:

```powershell
docker compose down
```

The named `mysql-data` volume keeps database data when containers are removed. To delete the containers **and** the database data, use `docker compose down -v`.

## How configuration reaches the containers

Compose reads `.env` for expressions such as `${MYSQL_PASSWORD}` in `compose.yaml`. Compose then passes only the values listed under each service's `environment` section into that container. For example:

1. `MYSQL_PASSWORD` is read from `.env`.
2. Compose passes it to MySQL as `MYSQL_PASSWORD` so the database initializes its app user.
3. Compose also passes it to ShopSphere as `SPRING_DATASOURCE_PASSWORD` so Spring Boot can connect to MySQL.
4. The app connects to the Compose service named `mysql`; Redis is reached by the service name `redis`.

These are runtime settings. They are not Java compiler arguments and are not baked into the app image. Do not pass production secrets as Docker build arguments: build arguments can be retained in build metadata or image layers. For production, use the hosting platform's secret manager or secret injection feature.

The local `src/main/resources/application.properties` is ignored by Git and excluded from the Docker build context. Compose supplies the container's required settings directly, so a developer's private settings file—and any local credentials in it—are not copied into the image.

## Rebuild after changes

- After changing Java code, resources, dependencies in `pom.xml`, or the `Dockerfile`, run `docker compose up --build`. Docker may reuse unchanged build layers, so `--build` does not necessarily rebuild everything from scratch.
- After changing only `.env` or `compose.yaml`, run `docker compose up --force-recreate` so the containers receive the updated runtime configuration. The image does not need rebuilding for environment-only changes.
- A normal `docker compose up` starts the existing containers/images when nothing needs rebuilding.

## Run tests

With Java 17 available, use the Maven Wrapper:

```powershell
.\mvnw.cmd test
```

The tests use an in-memory H2 database, so a local MySQL server is not needed. `OrderServiceConcurrencyTest` submits two order requests concurrently for one unit of stock and verifies that only one order succeeds.

## Main project files

- `Dockerfile` builds the Spring Boot JAR and creates the runtime image.
- `compose.yaml` runs the API, MySQL, and Redis and connects them on a private Compose network.
- `.dockerignore` prevents build output and Git metadata from being sent in the Docker build context.
- `.env.example` documents local environment variables; copy it to `.env` for local use.
- `src/main/java/.../common/exception` contains consistent JSON error responses for API errors.
