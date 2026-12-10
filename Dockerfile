# ---------- build stage: compile and package the jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
# copy the pom first so dependency downloads are cached between builds
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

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
