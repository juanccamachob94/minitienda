# syntax=docker/dockerfile:1

# ----------- Etapa 1: compilar -----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Primero solo el pom: esta capa (las dependencias) se reutiliza mientras el pom no cambie
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline

# Después el código: cada cambio recompila, pero no vuelve a descargar dependencias
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests \
  && cp target/*.jar app.jar

# ----------- Etapa 2: ejecutar -----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# No correr como root
RUN groupadd --system app && useradd --system --gid app app
USER app

COPY --from=build /app/app.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
