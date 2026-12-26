# Builds both services. SERVICE chooses which one the image runs: see docker-compose.yml
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY news-common news-common
COPY news-ingestion-service news-ingestion-service
COPY search-service search-service

# The integration tests need OpenSearch, so the tests are not run here. The cache avoids repeating the downloads
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:21-jre
ARG SERVICE
WORKDIR /app

COPY --from=build /app/${SERVICE}/target/*.jar app.jar

# Without administrator permissions
USER 1000
ENTRYPOINT ["java", "-jar", "app.jar"]
