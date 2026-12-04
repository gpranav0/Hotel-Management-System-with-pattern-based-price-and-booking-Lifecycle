FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn --batch-mode verify

FROM eclipse-temurin:17-jre AS backend
WORKDIR /app
COPY --from=build /workspace/target/hotel-management-0.1.0-backend.jar backend.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "backend.jar"]

FROM maven:3.9-eclipse-temurin-17 AS standalone-build
WORKDIR /workspace
COPY src/main/java ./src/main/java
COPY standalone ./standalone
RUN mvn --batch-mode -f standalone/pom.xml verify

FROM eclipse-temurin:17-jre AS console
WORKDIR /app
RUN mkdir data && chown 10001 data
COPY --from=standalone-build /workspace/standalone/target/hotel-management-standalone-0.1.0.jar hotel-management.jar
USER 10001
ENTRYPOINT ["java", "-cp", "hotel-management.jar", "org.waypoint.Main"]
