# Stage 1: compile and package the Spring Boot application.
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app

# Copy build metadata first so Docker can reuse downloaded dependencies
# when only application source files change.
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# Stage 2: run the packaged app without Maven or source code.
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/shopsphere-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
