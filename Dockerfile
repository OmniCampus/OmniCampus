# syntax=docker/dockerfile:1

# ---------------------------------------------------------------------------
# 1) Build the React SPA
# ---------------------------------------------------------------------------
FROM node:22-alpine AS spa
ARG STRIPE_PUBLISHABLE_KEY=""
ENV VITE_STRIPE_PUBLISHABLE_KEY=$STRIPE_PUBLISHABLE_KEY
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
# No lifecycle scripts, as in CI: esbuild's binary comes from its optional dependency.
RUN npm ci --ignore-scripts
COPY frontend/ ./
RUN npm run build -- --outDir dist --emptyOutDir

# ---------------------------------------------------------------------------
# 2) Build the backend with the SPA baked into the jar
# ---------------------------------------------------------------------------
FROM maven:3.10.2-eclipse-temurin-27 AS backend
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
COPY --from=spa /build/frontend/dist ./src/main/resources/static
RUN mvn -B -DskipTests package

# ---------------------------------------------------------------------------
# 3) Runtime image
# ---------------------------------------------------------------------------
# The Ubuntu 24.04 LTS image, not the moving 21-jre tag, which moved to Ubuntu 26.04 and carries Canonical Pebble
# with an old Go runtime.
FROM eclipse-temurin:21-jre-noble
# Takes the Ubuntu security fixes published after the base image was built, so the image scan (Trivy, QA Manual 3.4)
# finds no HIGH or CRITICAL with a fix in it.
RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/*
# The platform runs as an unprivileged user, as the simulator does.
RUN useradd --system --uid 10001 omnicampus
WORKDIR /app
COPY --from=backend /build/target/omnicampus-0.0.1-SNAPSHOT.jar app.jar
USER omnicampus
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
