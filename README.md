# Build Engine

Android-first local development environment for inspecting, editing, and building Android Gradle projects on ARM64 phones.

## Current implementation
- Native Android / Jetpack Compose interface
- ZIP import through the Android Storage Access Framework
- Safe ZIP extraction with path traversal and size checks
- Project file browser and text editor
- Workspace in a user-selected shared folder
- Local build handoff to Termux through its documented RUN_COMMAND service
- Debug APK build, build log viewing, and artifact opening
- No cloud build backend and no per-build service fees

## Runtime note
Android does not provide a general-purpose JDK/Gradle host environment to ordinary apps. The APK contains the IDE and runtime setup/bridge, while the actual ARM64 JDK, Gradle and Android build tools are installed in the companion Termux environment. This is a local on-device toolchain, not a fully self-contained JDK/SDK embedded in the APK.

To enable the bridge:
1. Install Termux from its official distribution source.
2. In Termux, enable external commands in `~/.termux/termux.properties` with `allow-external-apps = true`.
3. Restart Termux and grant storage access.
4. In Build Engine, choose a shared workspace folder.
5. Open Runtime and run the setup command.
6. Import a Gradle Android project ZIP and choose Build Debug APK.

Build Engine never silently runs imported Gradle scripts. Building a project executes its Gradle build logic; only build projects you trust.

## Build
GitHub Actions builds the debug APK on pushes to `main` and uploads it as an artifact.
