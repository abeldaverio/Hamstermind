# Hamstermind — Android app

Kotlin + Jetpack Compose client for the Hamstermind API. One folder per
component, so this sits next to `api/`, `database/` and `scraping/`.

Status: **scaffold only** (issue #70). It builds, installs and launches to a
placeholder screen. The real screens are #47–#50 (inventory, EPIC-6) and
#55–#58 (profile and showcase, EPIC-7); auth and pack opening are #27 and the
rest of EPIC-5.

## Build and run

Open **the `android/` folder** in Android Studio — not the repository root.
Studio expects the Gradle project at the top level of what you open, and the
root here is a multi-component repo with no Gradle build in it.

From the command line:

```bash
cd android
./gradlew assembleDebug                  # debug APK
./gradlew test                           # JVM unit tests, no device needed
./gradlew installDebug                   # push to a running emulator/device
./gradlew connectedDebugAndroidTest      # instrumented tests, needs a device
./gradlew lint                           # Android Lint report
```

`local.properties` is **not** committed — it holds an absolute path to the SDK
on one machine. Android Studio writes it on first open, so opening the project
once is enough.

Building only from the command line, in a clone Studio has never opened, needs
the SDK location from somewhere. Either export it:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"      # or wherever your SDK is
```

or write the file yourself:

```bash
echo "sdk.dir=$HOME/Android/Sdk" > android/local.properties
```

Without one of the two the build stops at *"SDK location not found"* — which,
to its credit, names both options and the exact file path it wanted.

### Emulator

Any AVD will do **as long as it targets API 26 or newer** — `minSdk` is 26, and
the APK will not install on anything older. Create one in Studio under *Device
Manager*, or check what you already have:

```bash
~/Android/Sdk/emulator/emulator -list-avds
~/Android/Sdk/emulator/emulator -avd <your-avd> &
./gradlew installDebug
```

If an older AVD is lying around from another project, check its API level
before blaming the build.

### Talking to the API from the emulator

`localhost` inside the emulator is the emulator, not your machine. The host is
reachable at **`10.0.2.2`**, so the API started with `npm run dev` in `api/`
is at `http://10.0.2.2:3000`.

Plain HTTP is blocked by Android from API 28 up, so `src/debug/` carries a
network security config that permits cleartext **for `10.0.2.2` and
`localhost` only**. It applies to debug builds and is absent from release. If
a request fails with `CLEARTEXT communication to … not permitted by network
security policy`, the host you are calling is not in
`app/src/debug/res/xml/network_security_config.xml`.

On a physical device, use `adb reverse tcp:3000 tcp:3000` and call
`http://localhost:3000`.

## The decisions this scaffold locks in

Issue #70 exists to settle these once, because they are the values that are
expensive to change later. Where a value differs from the proposal in the
ticket, the reason is given.

| Decision | Value | Why |
|---|---|---|
| Location | `android/` | One folder per component, beside `api/`, `database/`, `scraping/`. |
| Gradle module | `app` | Single module. Splitting into `:data`/`:ui` costs more than it gives at this size. |
| Package / `applicationId` | `kr.ac.cau.hamstermind` | Chung-Ang University reverse domain. `applicationId` is an app's identity to a device — changing it later is a different app, not a rename. |
| `minSdk` | 26 | Below 26 pulls in desugaring, multidex and non-adaptive launcher icons. Raising it later is cheap; lowering it means auditing every API call. |
| `compileSdk` | 37, minor 1 | **Differs from the ticket's "latest".** Compose 1.13 refuses to be consumed by anything below 37.1, so `compileSdkMinor = 1` is required, not cosmetic. |
| `targetSdk` | 37 | Android 17. |
| Java bytecode | 17 | The level the Android toolchain targets, declared via a Gradle **toolchain** so it does not depend on the machine's `java`. |
| UI | Compose + Material3 via the BOM | As proposed. One BOM version decides every Compose artifact. |
| Kotlin plugin | **none** | **Differs from the ticket.** AGP 9 compiles Kotlin itself; applying `org.jetbrains.kotlin.android` is now a hard error. The Compose *compiler* plugin is still needed and is applied. |
| Dependency versions | `gradle/libs.versions.toml` | Version catalog, so a bump happens in one place. |
| Gradle | 9.9.3, wrapper committed | Current stable. `distributionSha256Sum` is pinned in `gradle-wrapper.properties`, so a tampered distribution fails the build instead of executing. |
| Not committed | `local.properties`, `.idea/`, `build/`, `*.jks` | Machine-local, derived, or secret. See `.gitignore`. |

### Two that will bite whoever touches the build files

**AGP 9 has built-in Kotlin.** There is no `org.jetbrains.kotlin.android`
anywhere, and adding it back fails with *"The 'org.jetbrains.kotlin.android'
plugin is no longer required for Kotlin support since AGP 9.0."* Kotlin's
`jvmTarget` is not set either: under built-in Kotlin it defaults to
`compileOptions.targetCompatibility`, so the two cannot drift apart. The
Compose compiler plugin is separate and **is** required —
`buildFeatures { compose = true }` alone fails configuration.

**The Java toolchain is load-bearing.** Without the `java { toolchain { … } }`
block, Gradle compiles with the JVM that launched it — so the build depends on
whatever `java` happens to be on your PATH. If that is a JRE rather than a
JDK, it dies with *"Toolchain installation … does not provide the required
capabilities: [JAVA_COMPILER]"*, which mentions no version and sends you
looking in the wrong place. Android Studio's bundled JDK is newer than 17 and
works fine — the toolchain tells it to emit 17 bytecode regardless.

### The six lint warnings that are meant to stay

`./gradlew lint` reports **0 errors and 6 warnings**, all `NewerVersionAvailable`:

```
org.jetbrains.kotlin.plugin.compose        2.2.10 -> 2.4.21
org.jetbrains.kotlin.plugin.serialization  2.2.10 -> 2.4.21
org.jetbrains.kotlinx:kotlinx-serialization-json  1.9.0 -> 1.13.0
org.jetbrains.kotlinx:kotlinx-coroutines-test     1.10.2 -> 1.11.0
io.coil-kt.coil3:coil-compose                     3.3.0 -> 3.6.3
io.coil-kt.coil3:coil-network-okhttp              3.3.0 -> 3.6.3
```

Do not "fix" them. 2.2.10 is the Kotlin version AGP 9.5 compiles with, and
both compiler plugins (Compose, serialization) have to match the compiler they
plug into. The serialization runtime follows: 1.9.x is the line built for
Kotlin 2.2, newer ones need Kotlin 2.3. Coil 3.4+ needs kotlin-stdlib 2.3 for the
same reason, so it stays on 3.3.0. `kotlinx-coroutines-test` matches the
coroutines runtime on the classpath (1.10.2, pulled in by Coil): a test library
out of step with the runtime it drives is asking for odd failures. Lint compares against Maven Central
and has no idea AGP pins Kotlin. They move when AGP moves: AGP 9.6 ships
Kotlin 2.4.20, so bump `agp`, `kotlin` and `kotlinxSerialization` in
`gradle/libs.versions.toml` together, never one alone.

## Layout

```
android/
├── app/
│   ├── build.gradle.kts              module config; every value has its reason inline
│   └── src/
│       ├── main/java/kr/ac/cau/hamstermind/
│       │   ├── MainActivity.kt       single activity; every screen is a composable in it
│       │   ├── HamstermindApp.kt     Application: holds the single API client
│       │   ├── net/                  API client, shared by every screen — read net/README.md
│       │   ├── auth/                 token storage, session, register and login screens
│       │   ├── nav/                  navigation graph, driven by the session state
│       │   ├── booster/              booster screen: credits, countdown, opening
│       │   └── ui/theme/             Color/Type/Theme — placeholder palette, real one is #63
│       ├── main/res/                 strings, window theme, adaptive launcher icon
│       ├── debug/                    cleartext-to-localhost network config, debug only
│       ├── test/                     JVM tests
│       └── androidTest/              instrumented tests
├── gradle/libs.versions.toml         all dependency versions
├── settings.gradle.kts               repositories and the module list
└── build.gradle.kts                  root; declares plugins, applies none
```

## Deliberately not here yet

Navigation, DI and an image-loading library are **not** set up. The API
client is, in `net/` (#27): see its README before calling the API.
They belong to the tickets that need them, and guessing now would mean the
first real screen inherits choices nobody reviewed. Note that the card images
are plain HTTP URLs whose bytes a browser refuses cross-origin but Android does
not — see the image notes in the repository root `README.md` before wiring up
image loading in #47.
