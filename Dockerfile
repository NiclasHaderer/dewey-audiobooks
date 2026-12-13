# syntax=docker/dockerfile:1

# The web, jar, taglib and argon2 stages can each be replaced with a prebuilt directory through
# `docker buildx build --build-context <stage>=<dir>`, which is how CI reuses what its other jobs built.

FROM --platform=$BUILDPLATFORM node:24-slim AS web-build
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY web/ ./
RUN npm run build-routes && npm run build

FROM scratch AS web
COPY --from=web-build /src/web/dist /

FROM eclipse-temurin:25-jdk AS taglib-build
RUN apt-get update && apt-get install -y --no-install-recommends cmake g++ make && rm -rf /var/lib/apt/lists/*
WORKDIR /src
COPY . .
# Any source change reruns this step, so the build directory and Gradle's record of it (.gradle) are kept across
# builds to make that a no-op. Without the record, Gradle deletes the build directory as stale.
RUN --mount=type=cache,target=/root/.gradle,sharing=locked --mount=type=cache,target=/src/.gradle --mount=type=cache,target=/src/taglib/build \
    ./gradlew --no-daemon :taglib:buildNativeHost && cp -r taglib/build/nativeResources /out

FROM scratch AS taglib
COPY --from=taglib-build /out /

FROM eclipse-temurin:25-jdk AS argon2-build
RUN apt-get update && apt-get install -y --no-install-recommends cmake gcc libc6-dev make && rm -rf /var/lib/apt/lists/*
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon :argon2:buildNativeHost && cp -r argon2/build/nativeResources /out

FROM scratch AS argon2
COPY --from=argon2-build /out /

# Built once for every platform: each platform's TagLib and Argon2 libraries come from their stages and go on the classpath
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS jar-build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon :server:shadowJar -x :taglib:buildNativeHost -x :argon2:buildNativeHost && cp server/build/libs/dewey.jar /

FROM scratch AS jar
COPY --from=jar-build /dewey.jar /

FROM gcr.io/distroless/java25-debian13:nonroot
COPY --from=jar /dewey.jar /opt/dewey/dewey.jar
COPY --from=taglib / /opt/dewey/lib
COPY --from=argon2 / /opt/dewey/lib
COPY --from=web / /opt/dewey/web
# A new volume takes the owner of the directory it is mounted over, so /data has to exist and belong to nonroot for the
# server to write to it. Distroless has no shell to mkdir with.
COPY --chown=nonroot:nonroot <<EOF /data/.keep
EOF
# Ktor resolves the working directory at startup, and distroless's default of /home/nonroot is unreadable to any other
# uid the container is run as
WORKDIR /data
ENV DEWEY_DATA_DIR=/data \
    DEWEY_WEB_DIR=/opt/dewey/web
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["/usr/bin/java", "--enable-native-access=ALL-UNNAMED", "-cp", "/opt/dewey/dewey.jar:/opt/dewey/lib", "io.dewey.server.ApplicationKt"]
