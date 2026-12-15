# Overview

This application is designed to find the shortest path between an origin and destination based on distance or time, update traffic conditions for a road, submit ride requests for passengers, and match compatible requests into shared rides.

PostgreSQL is used as the relational database to store nodes and edges. The project is built with Spring Boot 4 and Java 17. For application configuration, refer to `src/main/resources/application.properties`.

# Design Decisions

Persistent data such as nodes and roads (edges) are stored in PostgreSQL, whereas incoming ride requests are stored in-memory and cleared when the application stops.

The scoring policy for matching rides is based on **saved travel time**. A pair of requests is marked as `MATCHED` if their saved time meets or exceeds the **120-second** threshold, or if either request has **10 seconds or less** remaining before expiration—provided all required shared-ride constraints (checked beforehand) are satisfied.

For ride matching and queue management (parts 4 and 5), the `synchronized` mechanism is used to prevent multiple threads from concurrently modifying the requests collection.

As specified by the project, the service exposes the following four API endpoints:

- `POST /routes`
- `PATCH /edges/{from}/{to}`
- `POST /rides`
- `GET /rides/{id}`

# How to Run & Test

## Prerequisites
- Java 17
- PostgreSQL (create the `road_planning` database and configure credentials in `application.properties`)

## Running the Application
1. First run with map import:
```bash
./gradlew bootRun --args='--app.map.file=sample-map.json'
```

2. Subsequent runs without the map file (uses persisted database data):
```bash
./gradlew bootRun
```

## Running Tests
```bash
./gradlew test --rerun-tasks
```