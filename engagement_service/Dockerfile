# Build from the repository root: docker build -f engagement_service/Dockerfile .
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# Gradle configures every project in settings.gradle, so each build file has to be present
COPY config/build.gradle config/
COPY common common
COPY auth_service/build.gradle auth_service/
COPY audio_service/build.gradle audio_service/
COPY engagement_service/build.gradle engagement_service/
COPY gateway/build.gradle gateway/
COPY engagement_service/src engagement_service/src
# bootJar only: `build` also makes a *-plain.jar, and two jars cannot be copied to one name below
RUN ./gradlew :engagement_service:bootJar --no-daemon && rm -f engagement_service/build/libs/*-plain.jar

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/engagement_service/build/libs/*.jar app.jar
USER app
# Configuration comes from a config server. To use an application.properties, mount it at
# /app/application.properties.
ENTRYPOINT ["java", "-jar", "app.jar"]
