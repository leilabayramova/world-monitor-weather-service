FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY --chmod=0755 gradlew .
COPY gradle ./gradle
COPY build.gradle settings.gradle ./
COPY src ./src
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S weather && adduser -S -G weather weather
WORKDIR /app
COPY --from=build /build/build/libs/weather-service.jar weather-service.jar
USER weather
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "weather-service.jar"]
