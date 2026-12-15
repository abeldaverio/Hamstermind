# `net/` — the API client

The only package shared between B (auth, packs) and C (inventory, profile).
It covers the whole frozen contract: **all 12 endpoints are declared**, so you
should never need to edit a file in here to build a screen. If you think you
do, talk to B first. A change here changes every screen.

## Getting the API

```kotlin
val api = (context.applicationContext as HamstermindApp).api
```

There is one instance per process, created in `HamstermindApp`. Never build
your own with `Network.createApi()` in app code. Each instance has its own
connection pool, and only the one in `HamstermindApp` is wired to the stored
token.

## Calling it

Every endpoint is a `suspend fun` returning `ApiResult<T>`. **Nothing throws**
for an HTTP error or a network failure. Call it from a coroutine (for example
`viewModelScope.launch`) and handle the three cases:

```kotlin
when (val result = api.getCollection(sort = CollectionSort.OBTAINED)) {
    is ApiResult.Success -> state = Loaded(result.data.items)
    is ApiResult.ApiError -> when (result.code) {
        ApiErrorCode.INVALID_CREDENTIALS -> { /* session dead: #31 handles it */ }
        else -> state = Failed(result.code)
    }
    is ApiResult.NetworkError -> state = ServerUnreachable // offer a retry
}
```

- **`Success(data)`**: 2xx. The two 204 endpoints (`deleteMe`,
  `clearShowcaseSlot`) give `Success(Unit)`.
- **`ApiError(code, message, httpStatus)`**: the server answered with an
  error. `code` is an `ApiErrorCode`, one entry per code in
  `api/src/errors.ts` plus `UNKNOWN`. `UNKNOWN` covers a code this build does
  not know, or a body that is not the API's JSON (a proxy's 502 page, for
  example). `message` is the server's English text. Choose the on-screen
  wording from `code` instead of showing `message`.
- **`NetworkError(cause)`**: no answer at all (server stopped, no network,
  timeout). Every call gives up after 12 s at most. Show "server unreachable",
  never an API error message.

## When the session dies: you do nothing

A 401 on a protected route means the session is over (token expired, account
deleted, database reset). **Do not handle it in your screen.**
`UnauthorizedInterceptor` sees every 401, ends the session, and the app goes
to Login with a "Session expired" message. Your call still returns its
`ApiError(INVALID_CREDENTIALS, 401)`, so just treat it like any other failure
and let the navigation take over.

Two kinds of 401 are **not** a dead session, and the interceptor leaves them
to the screen that made the call:

- `@PublicEndpoint` (`register`, `login`, `getPublicProfile`): on `login` it
  means wrong credentials.
- `@ChecksPassword` (`updateMe`, `deleteMe`): the password typed in the form is
  wrong. A typo in the delete-account dialog must not log the user out.

### Why an interceptor (#31)

The ticket offered two routes: an OkHttp interceptor in `net/`, or a
`SharedFlow` fed by each repository. The interceptor was chosen because it
covers **every** call, including the inventory and profile ones, without any
repository having to remember to report a 401. One place, nothing to forget.

How it fits together:

```
UnauthorizedInterceptor (net/, OkHttp thread)
  -> SessionEvents (auth/, a SharedFlow, one per process)
  -> SessionViewModel (main thread): wipes the token, state = Unauthenticated(expired = true)
  -> HamstermindNavHost resets the back stack to Login; MainActivity shows the snackbar
```

Each event carries the token the failing request sent, so:
- three parallel 401s give **one** logout and one message: the first one closes
  the session, and the other two find it already closed;
- a late 401 from a token that is no longer current is ignored. For example, a
  call that started before a logout and a new login.

## Tokens

`AuthInterceptor` adds `Authorization: Bearer <token>` to every request to the
API. There are three exceptions:

- Endpoints marked `@PublicEndpoint` never carry the header: `register`,
  `login` and `getPublicProfile`.
- If no token is stored, no header is sent. The interceptor never sends
  `Bearer null`.
- Requests to another host never get the token. **Do not reuse this client
  for images.** Load `HamsterDto.imageUrl` with Coil's own client.

The token comes from `HamstermindApp.tokens`, a `TokenStore` (`auth/`) that
persists it encrypted with an Android Keystore key. `net/` only sees the
`TokenProvider` interface. Saving the token after login and clearing it on
logout is the auth screens' job (#29 to #31), not yours.

## Base URL

The default is `http://10.0.2.2:3000/`, which is the host machine as seen from
the emulator. The value is set in `app/build.gradle.kts` and can be overridden
per build:

```bash
./gradlew installDebug -PapiBaseUrl=http://localhost:3000/   # physical device + adb reverse tcp:3000 tcp:3000
```

> **`10.0.2.2` needs a runtime permission from Android 16 up.** Private
> addresses are behind `ACCESS_LOCAL_NETWORK`, and an app that never asks has
> its connections dropped with no exception worth reading: OkHttp reports a
> plain connect failure and the screen says *"Server unreachable at
> 10.0.2.2:3000"* while `curl` from the same device works. `MainActivity` asks
> for it on start, and only when the configured host is not loopback —
> `localhost` over `adb reverse` is exempt and needs no dialog.

The mock (`cd api && MOCK=1 npm run dev`) and the real API both listen on
`:3000`. Switching between them is a server-side change only. The mock's error
triggers (`taken@example.com`, password `password`, and so on) are listed in
`api/README.md`.

## Decisions

| Decision | Why |
|---|---|
| Retrofit 3 + OkHttp 5 | Retrofit 3 ships the kotlinx-serialization converter itself, so there is no third-party converter to keep in step. |
| kotlinx.serialization, not Moshi | It is a Kotlin compiler plugin, so there is no reflection and no codegen step, and nullability is checked by the Kotlin types. |
| `kotlinx-serialization-json` pinned to 1.9.0 | It is the line built for Kotlin 2.2, the compiler AGP pins. Newer versions need Kotlin 2.3. Bump it together with `agp`. |
| Explicit `@SerialName`, no global snake_case strategy | The naming-strategy API is still experimental. |
| Response DTOs have **no default values** | A field missing from the JSON, or a typo in a `@SerialName`, fails the parse in `DtoParsingTest` instead of silently giving an always-empty field. |
| `ignoreUnknownKeys = true` | A field the server adds later must not crash an installed app. |
| `ApiResult` via a Retrofit `CallAdapter` | The alternative is a `safeCall { }` wrapper at each call site, and one forgotten wrapper throws into a screen. With the adapter, the interface cannot be called in a way that throws. |
| A 2xx whose body fails to parse **is rethrown**, not wrapped | It means the DTO is wrong, which is a bug to see crash in dev, not to disguise as "server unreachable". |
| Public routes marked by annotation, not matched by URL | The list lives on the endpoints it describes. |
| Dates kept as ISO `String` | `java.time.Instant.parse()` reads them (minSdk 26). There is no extra dependency to keep in step. |
| `PatchMeRequest.showcaseTitle` is a `TitleUpdate` | `PATCH /me` needs three states (unchanged, set, cleared), and a plain `String?` cannot express "cleared". |
| Body logging (`HttpLoggingInterceptor`) in debug only | It prints passwords and tokens to logcat. Read it with `adb logcat -s HamstermindHttp`. |

## Tests

```bash
./gradlew testDebugUnitTest      # JVM, no device or server needed
```

- `DtoParsingTest`: every DTO against the spec's examples, and every request
  body's JSON keys.
- `NetworkTest`: the real client against a local `MockWebServer`. It covers
  the headers, the error mapping, non-JSON bodies, a stopped server, 204s and
  query encoding.
- `ApiErrorCodeTest`: reads `api/src/errors.ts` and fails if the enum drifts
  from it.
- `LiveApiTest`: the 12 endpoints against a running API. It is skipped unless
  `HAMSTERMIND_API_URL` is set:

  ```bash
  cd api && MOCK=1 npm run dev     # other terminal
  cd android && HAMSTERMIND_API_URL=http://localhost:3000/ ./gradlew testDebugUnitTest --tests '*LiveApiTest*'
  ```
