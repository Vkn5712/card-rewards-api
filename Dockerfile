# One build for all three services: docker build --target card-api|auth-server|portal .

# ---- build stage: compile and package every module ---------------------------------------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY auth-server/ auth-server/
COPY card-api/ card-api/
COPY portal/ portal/
# The cache mount keeps downloaded libraries between builds.
RUN --mount=type=cache,target=/root/.m2 \
    sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q package -DskipTests

# ---- run stages: JRE only, non-root user ----------------------------------------------------
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app
RUN adduser -S -H app
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"

FROM runtime AS auth-server
COPY --from=build /app/auth-server/target/auth-server-*.jar app.jar
EXPOSE 9000
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS portal
COPY --from=build /app/portal/target/portal-*.war app.war
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.war"]

FROM runtime AS card-api
COPY --from=build /app/card-api/target/card-api-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
