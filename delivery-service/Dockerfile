# Stage 1: build the jar with the project's own Maven wrapper (no Maven needed on the host).
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
# Copy only the build files first: the dependency download layer is cached until pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package

# Stage 2: run the jar on a small JRE image, without the JDK, Maven or the sources.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Never run the service as root inside the container.
RUN addgroup -S app && adduser -S app -G app
USER app
COPY --from=build /workspace/target/*.jar app.jar
# Use at most 75% of the memory Docker gives the container.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
