# syntax=docker/dockerfile:1

# Fleet telemetry simulator (SCRUM-80), in its own container.

FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 simulator
WORKDIR /app
COPY --from=build /build/target/fleet-simulator.jar app.jar
USER simulator
ENTRYPOINT ["java", "-jar", "app.jar"]
