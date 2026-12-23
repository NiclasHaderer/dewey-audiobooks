set shell := ["bash", "-euo", "pipefail", "-c"]

port := env("DEWEY_PORT", "8080")
api := "http://localhost:" + port + "/api"

default:
    @just --list

# Regenerate the Kotlin, TypeScript and Go clients and the CLI commands from the server's routes
generate: && format
    ./gradlew :server:generateClients

format:
    ./gradlew ktlintFormat
    ./gradlew -p web/android :app:ktlintFormat
    gofmt -l -w cli
    cd web && npm run format

build: build-server build-web build-cli

build-server *gradle_args:
    ./gradlew :server:installDist {{ gradle_args }}

build-web release="dev":
    cd web && npm run build-routes && VITE_RELEASE={{ release }} npm run build

# Builds the Android app's debug APK with the current web build as its pages
build-android: sync-android
    ./gradlew -p web/android :app:assembleDebug

# Builds the APK a release ships, signed with the key in ANDROID_KEYSTORE and ANDROID_KEYSTORE_PASSWORD
build-android-release version: (sync-android version)
    ./gradlew -p web/android :app:assembleRelease -PreleaseTag={{ version }}

[private]
sync-android release="dev": (build-web release)
    cd web && npm run gen-android-resources && npx cap sync android

build-native *gradle_args:
    ./gradlew collectNatives {{ gradle_args }}

build-cli:
    cd cli && go build -o ../build/dewey .

# Cross-compiles the CLI for every platform a release ships, with the checksums that dewey update and the installers check
build-cli-release version:
    #!/usr/bin/env bash
    set -euo pipefail
    out="$PWD/build/release/{{ version }}"
    mkdir -p "$out"
    cd cli
    for target in darwin/amd64 darwin/arm64 linux/amd64 linux/arm64 windows/amd64 windows/arm64; do
      os=${target%/*}
      arch=${target#*/}
      name="dewey-$os-$arch"
      if [[ $os == windows ]]; then name+=.exe; fi
      CGO_ENABLED=0 GOOS=$os GOARCH=$arch go build -trimpath \
        -ldflags "-s -w -X github.com/NiclasHaderer/dewey-audiobooks/cli/internal/app.Version={{ version }}" \
        -o "$out/$name" .
    done
    cd "$out"
    shasum -a 256 dewey-* > SHA256SUMS

[no-cd]
[no-exit-message]
[positional-arguments]
cli *args: build-cli
    @"{{ justfile_directory() }}/build/dewey" "$@"

lint: lint-server lint-web lint-android lint-cli

lint-server:
    ./gradlew ktlintCheck

# Lints only the app's module, because Capacitor's own module from node_modules fails lint and is not ours to fix
lint-android:
    ./gradlew -p web/android :app:ktlintCheck :app:lintDebug

lint-web:
    cd web && npm run build-routes && npm run typecheck && npm run lint

lint-cli:
    cd cli && go vet ./... && go vet -tags e2e ./...

test: test-server test-web test-cli test-android

test-server *gradle_args:
    ./gradlew check {{ gradle_args }}

test-web:
    cd web && npm run test

test-native *gradle_args:
    ./gradlew testNatives {{ gradle_args }}

test-cli:
    cd cli && go test ./...

test-android:
    ./gradlew -p web/android :app:testDebugUnitTest

# Runs the CLI end-to-end tests against the installed server, so run build-server first unless CI provides it
test-cli-e2e: (_with-server "server/build/install/server/bin/server" ("cd cli && DEWEY_E2E_URL=http://localhost:" + port + " go test -tags e2e -count=1 ./e2e/..."))

# Starts the server and the web dev server, seeding a user and a library on the first start
dev: (_with-server "./gradlew :server:run" "cd web && npm run dev")

# Starts the server alone, the arguments go to Gradle
start-server *gradle_args: (_with-server ("./gradlew :server:run " + gradle_args) "wait")

# Runs the command once the server is up and seeded, and stops the server when the command exits
_with-server server command:
    #!/usr/bin/env bash
    set -euo pipefail

    # Job control puts the server in a process group of its own, so stopping it reaches Gradle's children but not
    # just or whatever called it, which kill 0 would take down with it and fail the run
    set -m
    {{ server }} &
    server=$!
    set +m
    trap 'trap - EXIT INT TERM; kill -- -'"$server"' 2>/dev/null || true' EXIT INT TERM
    until nc -z localhost {{ port }} 2>/dev/null; do
      kill -0 "$server" 2>/dev/null || exit 1
      sleep 1
    done

    user='{"username":"test","password":"testtest"}'
    if curl -sf -o /dev/null -H 'Content-Type: application/json' -d "$user" "{{ api }}/auth/register"; then
      token=$(curl -sSf -H 'Content-Type: application/json' -d "$user" "{{ api }}/auth/login" |
        sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
      curl -sSf -o /dev/null -H "Authorization: Bearer $token" -H 'Content-Type: application/json' -d '{
        "name": "Test",
        "icon": null,
        "folders": ["'"$PWD"'/test-resources"],
        "preferEmbeddedMetadata": false,
        "metadataAgents": [{"name": "audible"}],
        "combineMetadataAgentFields": true,
        "fileScanners": [{"name": "AudioTagScanner"}, {"name": "AudioFolderScanner"}],
        "combineFileScannerFields": true,
        "language": "English",
        "region": "US"
      }' "{{ api }}/libraries"
    fi

    {{ command }}
