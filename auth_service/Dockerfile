FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app
COPY . .
# bootJar only: `build` also makes a *-plain.jar, and two jars cannot be copied to one name below
RUN ./gradlew bootJar -x test --no-daemon && rm -f build/libs/*-plain.jar

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/build/libs/*.jar app.jar
USER app
# Configuration comes from a
# config server. To use an application.properties, mount it at /app/application.properties.
ENTRYPOINT ["java", "-jar", "app.jar"]
