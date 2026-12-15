# The APK

`Hamstermind-0.1.0.apk` is the build handed in for the course. It is the
`release` variant of `android/`, built from this repository at the commit the
file was committed in.

| | |
|---|---|
| Application id | `kr.ac.cau.hamstermind` |
| Version | `0.1.0` (`versionCode` 1) |
| Minimum Android | API 26 (Android 8.0) |
| Backend it talks to | `http://10.0.2.2:3000/` |
| Signature | the Android debug key — see below |

## It is an emulator build, on purpose

`10.0.2.2` is the address the Android emulator uses for "the machine the
emulator is running on". It does not resolve anywhere else, so this APK
installed on a physical phone will start, show the login screen and fail every
request. That is the documented trade-off: the demo runs on an emulator with
the backend on the same laptop, which needs no network setup and no public
server.

To point a build at something else, rebuild with the base URL as a property —
it is compiled into `BuildConfig.API_BASE_URL` and must end with a slash:

```bash
cd android
./gradlew assembleRelease -PapiBaseUrl=http://192.168.1.20:3000/
```

A physical device over USB can also reach the laptop without changing the
build, by forwarding the port the other way:

```bash
adb reverse tcp:3000 tcp:3000      # then use a build with localhost:3000
```

## Running it

Start the backend first, from the repository root:

```bash
cp database/.env.example database/.env     # once
cp api/.env.example api/.env               # once
docker compose up -d db
cd api && npm install && npm run dev
```

Then install the APK on a running emulator:

```bash
adb install -r release/Hamstermind-0.1.0.apk
```

Register a new account from the app, or sign in with the seeded demo account
(`npm run seed:demo` in `api/`, see the project README):

```
demo@hamstermind.local
hamstermind-demo
```

## Two build choices worth knowing

**It is signed with the debug key.** A release build with no signing
configuration produces `app-release-unsigned.apk`, which `adb install` refuses.
The alternative — committing a private upload key next to the code so every
teammate can sign — is worse than using the key every Android install already
generates. The app is not published, so nothing depends on the signature's
identity. `android/app/build.gradle.kts` says so at the line that sets it.

**Minification is off.** `isMinifyEnabled = false`: R8 would need keep rules
for the Retrofit interfaces and the serialisation models, and a half-configured
shrinker fails at runtime in the release build only. Not a trade worth making
for a deliverable.
