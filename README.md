# OmniCampus

[![CI](https://github.com/OmniCampus/OmniCampus/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/OmniCampus/OmniCampus/actions/workflows/ci.yml)
[![End-to-end tests](https://github.com/OmniCampus/OmniCampus/actions/workflows/e2e.yml/badge.svg?branch=main)](https://github.com/OmniCampus/OmniCampus/actions/workflows/e2e.yml)
[![Load tests](https://github.com/OmniCampus/OmniCampus/actions/workflows/load.yml/badge.svg?branch=main)](https://github.com/OmniCampus/OmniCampus/actions/workflows/load.yml)
[![Latest iteration](https://img.shields.io/github/v/tag/OmniCampus/OmniCampus?label=iteration)](https://github.com/OmniCampus/OmniCampus/tags)

![Java 21](https://img.shields.io/badge/Java-21-437291?logo=openjdk&logoColor=white)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6DB33F?logo=springboot&logoColor=white)
![React 18](https://img.shields.io/badge/React-18-20232A?logo=react)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)

## Project abstract

**OmniCampus: campus e-bike service.** Group project of Software Testing and Quality (TQS), University of Aveiro, 2026/27.

OmniCampus is a light-mobility fleet offered as a service to a university. An operator runs a fleet of e-bikes for the (fictional) University of Vale Sereno. Students and staff find bikes on a map of charging terminals and use them in two ways: **short reservations** between terminals, and **rental plans** that keep a bike reserved for one month, a semester or a year. Plan bikes are allocated through a **waiting list with priority rules** set by the university, and **fines** for overtime, late return, repeated no-shows and damage keep the service fair. The operator maintains the fleet within an SLA, helped by telemetry from a fleet simulator, and the university's Mobility Office sets the rules of use and follows the service through KPIs.

Built with Spring Boot (Java 21), PostgreSQL, a React web UI, an MQTT fleet simulator and Stripe in test mode for the payments.

Payments in the deployed app run through **Stripe test mode** using Stripe Elements: save a card tokenised by Stripe (test card `4242 4242 4242 4242`, any future expiry, any CVC) on the Plans page, then pay a plan or fine. No real money moves.

## Project team

| Name | Student number | Role |
|---|---|---|
| David Cálix | 125043 | Product Owner |
| João Silva | 120610 | Team Coordinator |
| Gabriel Riquito | 126427 | QA Engineer |
| Afonso Santos | 125834 | DevOps Master |

All members are developers. Roles: Team Coordinator, Product Owner, QA Engineer, DevOps Master.

## Project bookmarks

| Resource | Link |
|---|---|
| Jira backlog | https://omni-campus.atlassian.net/browse/SCRUM |
| Product Specification report | [docs/productSPECS.md](docs/productSPECS.md) ([PDF](docs/productSPECS.pdf)) |
| Quality Manual | [docs/QAManual.md](docs/QAManual.md) ([PDF](docs/QAManual.pdf)) |
| Epics, user stories and business rules | [docs/requirements/epics-and-user-stories.md](docs/requirements/epics-and-user-stories.md) |
| Architecture proposal | [docs/architecture/architecture-proposal.md](docs/architecture/architecture-proposal.md) |
| CI pipeline | [GitHub Actions](https://github.com/OmniCampus/OmniCampus/actions) |
| API documentation (Swagger UI) | http://deti-tqs-07.ua.pt/swagger-ui/index.html |
| Static analysis dashboard (SonarCloud) | https://sonarcloud.io/dashboard?id=OmniCampus_OmniCampus |
| Observability dashboard | http://deti-tqs-07.ua.pt/grafana/ |
| Deployed application | http://deti-tqs-07.ua.pt/ (course VM) |
