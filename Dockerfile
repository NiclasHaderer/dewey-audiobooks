# syntax=docker/dockerfile:1

# The web, jar and native stages can each be replaced with a prebuilt directory through
# `docker buildx build --build-context <stage>=<dir>`, which is how CI reuses what its other jobs built.

FROM --platform=$BUILDPLATFORM node:24-slim AS web-build
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY web/ ./
RUN npm run build-routes && npm run build

FROM scratch AS web
COPY --from=web-build /src/web/dist /

FROM eclipse-temurin:25-jdk AS native-build
RUN apt-get update && apt-get install -y --no-install-recommends cmake g++ make && rm -rf /var/lib/apt/lists/*
WORKDIR /src
COPY . .
# Any source change reruns this step, so the build directories and Gradle's record of them (.gradle) are kept across
# builds to make that a no-op. Without the record, Gradle deletes the build directories as stale.
RUN --mount=type=cache,target=/root/.gradle,sharing=locked --mount=type=cache,target=/src/.gradle \
    --mount=type=cache,target=/src/taglib/build --mount=type=cache,target=/src/argon2/build \
    ./gradlew --no-daemon collectNatives && cp -r build/nativeResources /out

FROM scratch AS native
COPY --from=native-build /out /

# Built once for every platform: each platform's native libraries come from the native stage and go on the classpath
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS jar-build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon :server:shadowJar -PprebuiltNatives && cp server/build/libs/dewey.jar /

FROM scratch AS jar
COPY --from=jar-build /dewey.jar /

FROM gcr.io/distroless/java25-debian13:nonroot
COPY --from=jar /dewey.jar /opt/dewey/dewey.jar
COPY --from=native / /opt/dewey/lib
COPY --from=web / /opt/dewey/web
# A new volume takes the owner of the directory it is mounted over, so /data has to exist and belong to nonroot for the
# server to write to it. Distroless has no shell to mkdir with.
COPY --chown=nonroot:nonroot <<EOF /data/.keep
EOF
# Ktor resolves the working directory at startup, and distroless's default of /home/nonroot is unreadable to any other
# uid the container is run as
WORKDIR /data
ENV DEWEY_DATA_DIR=/data \
    DEWEY_WEB_DIR=/opt/dewey/web \
    JDK_JAVA_OPTIONS="-XX:G1PeriodicGCInterval=60000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30" \
    MALLOC_ARENA_MAX=2
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["/usr/bin/java", "--enable-native-access=ALL-UNNAMED", "-cp", "/opt/dewey/dewey.jar:/opt/dewey/lib", "io.dewey.server.ApplicationKt"]
