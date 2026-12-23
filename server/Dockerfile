# Build from the repository root: docker build -f server/Dockerfile -t safe-road .
FROM gradle:8.14-jdk21 AS build
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY core core
COPY server server
RUN gradle :server:installDist -PskipAndroid --no-daemon

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/server/build/install/server ./
COPY data data
USER nobody
ENV PORT=8080 JAVA_OPTS="-Xmx768m"
EXPOSE 8080
CMD ["bin/server"]
