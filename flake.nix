{
  description = "Development environment for dewey";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { self, nixpkgs }: let
    systems = [ "aarch64-darwin" "x86_64-darwin" "x86_64-linux" "aarch64-linux" ];
    # The Android SDK is unfree and nixpkgs only builds it once its license is accepted.
    forAllSystems = f: nixpkgs.lib.genAttrs systems (system: f (import nixpkgs {
      inherit system;
      config = { allowUnfree = true; android_sdk.accept_license = true; };
    }));
    # The store is read-only, so Gradle cannot fetch what is missing. The platform matches compileSdkVersion in
    # web/android/variables.gradle and the build tools are the ones the Android Gradle plugin defaults to. System images
    # come for every listed platform, and nixpkgs files the ones for 37 as "37.0", so the emulator runs Android 36.
    androidSdk = pkgs: (pkgs.androidenv.composeAndroidPackages {
      platformVersions = [ "36" "37" ];
      buildToolsVersions = [ "36.0.0" ];
      includeEmulator = true;
      includeSystemImages = true;
      systemImageTypes = [ "google_apis" ];
      abiVersions = [ (if pkgs.stdenv.hostPlatform.isAarch64 then "arm64-v8a" else "x86_64") ];
    }).androidsdk;
  in {
    formatter = forAllSystems (pkgs: pkgs.nixfmt);

    devShells = forAllSystems (pkgs: let android = androidSdk pkgs; in {
      default = pkgs.mkShell {
        packages = with pkgs; [
          jdk25              # Gradle runs on it; :taglib and :argon2 need the FFM API
          clang              # builds the bundled TagLib fork and Argon2
          cmake
          gnumake
          # Regenerates the committed FFM bindings. jextract's libclang does not know the macOS SDK, so headers that
          # include <stdint.h> fail to parse without it on the include path.
          (writeShellScriptBin "jextract" ''
            ${lib.optionalString stdenv.hostPlatform.isDarwin ''export C_INCLUDE_PATH="$SDKROOT/usr/include''${C_INCLUDE_PATH:+:$C_INCLUDE_PATH}"''}
            exec ${jextract}/bin/jextract "$@"
          '')
          git
          ffmpeg             # regenerates the audio test fixtures
          atomicparsley      # writes the mp4 freeform tags ffmpeg cannot
          actionlint
          ktlint
          fnm
          go_1_27            # builds the cli, gofmt formats its generated code
          just               # runs the recipes in the justfile
          android            # builds the Capacitor Android app, adb and the emulator
        ];

        shellHook = ''
          # Overrides whatever the login shell exported, so ./gradlew always runs on 25.
          export JAVA_HOME="${pkgs.jdk25.home}"
          export ANDROID_HOME="${android}/libexec/android-sdk"
        '';
      };
    });
  };
}
