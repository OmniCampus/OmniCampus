# syntax=docker/dockerfile:1

# ---------------------------------------------------------------------------
# 1) Build the React SPA
# ---------------------------------------------------------------------------
FROM node:22-alpine AS spa
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
# No lifecycle scripts, as in CI: esbuild's binary comes from its optional dependency.
RUN npm ci --ignore-scripts
COPY frontend/ ./
RUN npm run build -- --outDir dist --emptyOutDir

# ---------------------------------------------------------------------------
# 2) Build the backend with the SPA baked into the jar
# ---------------------------------------------------------------------------
FROM maven:3.10.0-eclipse-temurin-27 AS backend
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
COPY --from=spa /build/frontend/dist ./src/main/resources/static
RUN mvn -B -DskipTests package

# ---------------------------------------------------------------------------
# 3) Runtime image
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jre
# The platform runs as an unprivileged user, as the simulator does.
RUN useradd --system --uid 10001 omnicampus
WORKDIR /app
COPY --from=backend /build/target/omnicampus-0.0.1-SNAPSHOT.jar app.jar
USER omnicampus
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
