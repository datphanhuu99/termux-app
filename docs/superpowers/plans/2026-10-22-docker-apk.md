# Docker APK implementation plan

**Goal:** Build debug/release APKs on container startup and export them to output.

**Architecture:** Compose mounts source read-only, with persistent build and Gradle
volumes. An entrypoint builds with a compatible Gradle and optionally signs release.

**Tech Stack:** Docker Compose, Bash, JDK 17, Android SDK/NDK, Gradle 8.13.

- [x] Add Dockerfile, compose.yaml and minimal .dockerignore for the SDK image.
- [x] Add docker/build-apk.sh with variant validation, isolated source sync,
  build failure propagation, staged APK export and optional verified release signing.
- [x] Add .env.example, ignore secrets/output, and docs/docker-build.md.
- [x] Verify `bash -n docker/build-apk.sh`, `docker compose config --quiet`, and
  mocked debug/release/signing/error flows. All passed, including preserved output
  on build failure. Real Docker build unavailable: access to Docker socket denied.
