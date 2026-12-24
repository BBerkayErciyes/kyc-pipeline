# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# The cache mount keeps downloaded dependencies between builds. Tests run in CI, not here.
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -q -ntp -DskipTests package && mv target/core-backend-*.jar /app.jar

FROM eclipse-temurin:21-jre-alpine
# The worker uses the same uid, because both open files in the shared uploads volume.
RUN adduser -D -H -u 10001 app && mkdir -p /data/uploads /data/secrets && chown -R app /data && chmod 700 /data/secrets
COPY --from=build /app.jar /app/app.jar
COPY docker-entrypoint.sh /app/
USER app
WORKDIR /app
ENV STORAGE_ROOT=/data/uploads
EXPOSE 8081
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/readiness || exit 1
ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
