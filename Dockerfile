# ---------- build stage: compile and package the jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
# Build machines share IPs, so Maven Central returns 429. Use a mirror and retry.
COPY maven-settings.xml /root/.m2/settings.xml
COPY pom.xml .
COPY src ./src
RUN mvn -B -q package -DskipTests \
      -Dmaven.wagon.http.retryHandler.count=5 \
      -Dmaven.wagon.httpconnectionManager.ttlSeconds=120

# ---------- run stage: small JRE image, non-root user ----------
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/job-platform.jar app.jar
COPY entrypoint.sh /app/entrypoint.sh
RUN chmod +x /app/entrypoint.sh
USER app
EXPOSE 8080
# The entrypoint converts a platform-provided DATABASE_URL into JDBC form before starting.
ENTRYPOINT ["/app/entrypoint.sh"]