# syntax=docker/dockerfile:1

# Fleet telemetry simulator (SCRUM-80), in its own container.

FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

# The Ubuntu 24.04 LTS image, not the moving 21-jre tag, which moved to Ubuntu 26.04 and carries Canonical Pebble
# with an old Go runtime.
FROM eclipse-temurin:21-jre-noble
# Takes the Ubuntu security fixes published after the base image was built, so the image scan (Trivy, QA Manual 3.4)
# finds no HIGH or CRITICAL with a fix in it.
RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/*
RUN useradd --system --uid 10001 simulator
WORKDIR /app
COPY --from=build /build/target/fleet-simulator.jar app.jar
USER simulator
ENTRYPOINT ["java", "-jar", "app.jar"]
