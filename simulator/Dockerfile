# syntax=docker/dockerfile:1

# Fleet telemetry simulator (SCRUM-80), in its own container.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
# Takes the Ubuntu security fixes published after the base image was built, so the image scan (Trivy, QA Manual 3.4)
# finds no HIGH or CRITICAL with a fix in it.
RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && rm -f /usr/bin/pebble
RUN useradd --system --uid 10001 simulator
WORKDIR /app
COPY --from=build /build/target/fleet-simulator.jar app.jar
USER simulator
ENTRYPOINT ["java", "-jar", "app.jar"]
