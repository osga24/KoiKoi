# 後端：用 Gradle 建置 jar，執行時只留 JRE
FROM gradle:9.9.4-jdk25 AS build
WORKDIR /src
COPY settings.gradle.kts ./
COPY core core
COPY server server
RUN --mount=type=cache,target=/root/.gradle gradle :server:bootJar --no-daemon -q

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/server/build/libs/server.jar app.jar
USER nobody
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
