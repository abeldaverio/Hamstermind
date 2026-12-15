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

Plain HTTP is blocked by Android from API 28 up, so the app carries a network
security config that permits cleartext **for `10.0.2.2` and `localhost`
only**. It lives in `src/main/`, not in a debug overlay, because the APK handed
in (see [`release/`](../release/)) runs the same demo against the same local
API — a release build without it fails every call. If a request fails with
`CLEARTEXT communication to … not permitted by network security policy`, the
host you are calling is not in
`app/src/main/res/xml/network_security_config.xml`.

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

## A pack opening whose response is lost

`POST /me/packs/open` spends a credit and writes the cards server-side. If
the response never comes back, the app cannot know whether that happened.
The endpoint has no idempotency key, so a retry cannot be told apart from a
second opening.

**Decision: the opening is never retried, by anyone.**

- **Not by the app.** On a network failure the ViewModel shows a message and
  stops there. It never sends the opening again on its own.
- **Not by OkHttp.** `openPack` is marked `@NonIdempotent` (`net/`), which
  gives it a client with `retryOnConnectionFailure = false`.
  `NetworkTest` checks that a dropped connection is not replayed. That test
  fails if the retries are switched back on.
- **Not by a generic retry interceptor.** Never add one to `net/`: it would
  retry this call too.

**Why:** a retry after a lost response spends a **second** credit, for a pack
the player believes is the first. Losing one booster is the lesser harm,
because the timer gives one back within 10 minutes. Spending two is worse.

**What the player sees** depends on whether the request can have reached the
server:

| Failure | Message | Credit shown |
|---|---|---|
| The connection could not even be made (airplane mode before the tap, server down): `ConnectException`, `UnknownHostException`, `NoRouteToHostException` | "Server unreachable", with **Retry** | unchanged: nothing was spent |
| Anything after the request left (timeout, connection reset, response cut off) | "Connection lost during the opening. It may have gone through: check your inventory before opening another one.", with **Refresh** | unchanged until the server says otherwise |

**Retry** and **Refresh** only call `GET /me`, never the opening. After that,
the credit on screen is the server's own.

Two settings make the second row mean what it says:

- **A fresh connection for every opening.** The `@NonIdempotent` client keeps
  no idle connections. When it reused pooled ones, an opening sent just as
  Node closed an idle socket (its keep-alive timeout is 5 s) failed without
  ever being processed. The player was then told it "may have gone through"
  for nothing. This was reproduced on the emulator, and it is gone with fresh
  connections (4 openings out of 4 succeeded around the 5 s mark).
- **A 30 s timeout on this call** (12 s elsewhere). A short timeout on a call
  that succeeds server-side is exactly how a response gets lost.

`GET /me/collection` is not called by Refresh, although the ticket suggests
it: no screen here shows the collection, and the inventory (#47) loads it
itself when opened.

## Account settings (#67)

`settings/` holds the Update and Delete of the account: pseudo, email and
showcase title (`PATCH /me`, only the changed fields are sent), a password
change, and the account deletion (`DELETE /me`).

**Where it is reached from.** The ticket puts it under the profile, which is
C's screen (#55) and does not exist yet. Until then a **Settings** button sits
on the booster screen, next to Log out. The profile only has to call
`nav.navigate(SettingsRoute)` to add its own entry.

**The pseudo on the home screen.** The booster screen shows "Signed in as …",
read from `GET /me` each time it comes back to the foreground, so a rename is
visible as soon as Settings is closed. The profile header will get the same for
free, provided it loads `GET /me` when it is shown.

**Deletion** needs the dialog's own button and the password typed again; the
button stays disabled while the field is empty. On the `204` the token is wiped
**before** the screen hears about it (`ApiAccountRepository`), then the session
goes to Login the way a logout does. Nothing is left to send a request with the
dead token, so there is no "Session expired" message and no `GET /me` loop.

**Telling a wrong password from a dead session.** `PATCH /me` and `DELETE /me`
are `@ChecksPassword`: their `401` is not a logout, since a typo in the dialog
must not end the session. But the server answers the same `401` when the token
itself is dead (account deleted from another device, database reset), and the
user would then be told "wrong password" forever. So a `401` on these two calls
is followed by one `GET /me`: a `200` means the password was wrong, and a `401`
goes through the usual interceptor, which ends the session. The same probe
settles a deletion whose `204` was lost: the retry gets a `401` (the user no
longer exists), the probe gets one too, and the app lands on Login.

The two tests that need state (`SettingsEndToEndTest`: a rename visible on the
home screen, and logging in again with a changed password) are **skipped on
the mock**, which keeps no state. They run against the real API:

```bash
docker compose up -d db && cd api && npm run dev    # instead of MOCK=1
```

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
│       │   ├── settings/             account settings: edit profile, password, delete
│       │   └── ui/theme/             Color/Type/Theme — placeholder palette, real one is #63
│       ├── main/res/                 strings, window theme, launcher icon, network config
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
