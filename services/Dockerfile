# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk-noble AS build
ARG SERVICE
WORKDIR /workspace/services
COPY proto /workspace/proto
COPY services ./
RUN --mount=type=cache,target=/root/.gradle,sharing=locked ./gradlew ":${SERVICE}:bootJar" --no-daemon
RUN java -Djarmode=tools -jar "${SERVICE}/build/libs/app.jar" extract --layers --launcher --destination /extracted

FROM eclipse-temurin:25-jre-noble AS production
RUN apt-get update --error-on=any && apt-get upgrade --yes && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
USER 10001:10001
EXPOSE 8080 9090
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
