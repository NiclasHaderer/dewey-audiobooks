# Dewey

Dewey is a self-hosted audiobook server. It organizes your files into books, finds the covers and descriptions, and remembers where you stopped.

**[Website](https://dewey-audiobooks.com)** | **[Documentation](https://dewey-audiobooks.com/docs/)** | **[Roadmap](https://dewey-audiobooks.com/docs/roadmap/)**

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://dewey-audiobooks.com/img/readme-dark.webp">
  <img alt="The Dewey home page on a computer and on a phone, with the books you are listening to and the next ones in your series" src="https://dewey-audiobooks.com/img/readme-light.webp">
</picture>

## Install

Dewey runs in Docker on `amd64` and `arm64`. Follow the [Docker guide](https://dewey-audiobooks.com/docs/install/docker/), or the [unRAID guide](https://dewey-audiobooks.com/docs/install/unraid/).

## Development

I like to manage my development environment with [Nix](https://nixos.org/) and [direnv](https://direnv.net/). You can of course also do it more conventionally. In that case, you need to install:

- just - as a command runner
- JDK 25 - for the server
- CMake 3.20 or newer and a C++17 compiler, like Clang or GCC - for the native libraries of the server
- Node.js 24 - for the ui
- Go 1.27.3 or newer, for the command line client
- The Android SDK with platform 37, for the Android app

```bash
git clone --recurse-submodules https://github.com/NiclasHaderer/dewey-audiobooks.git
cd dewey-audiobooks
cd web && npm ci
just dev
```

This starts the server and the web app on http://localhost:5173 with a few test books. Log in as `test` with the password `testtest`.

Run `just` to see all commands. `just lint` and `just test` check your changes.

The website and documentation live in [their own repository](https://github.com/NiclasHaderer/dewey-docs).

## License

[AGPL-3.0](./LICENSE)
