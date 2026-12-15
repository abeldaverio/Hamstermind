plugins {
    // Kotlin itself needs no plugin: AGP 9 compiles it. See the root build
    // file. The Compose COMPILER is a separate thing and is still required —
    // `buildFeatures { compose = true }` below fails without it.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    // `namespace` is the package the generated R and BuildConfig classes land
    // in. It is deliberately the same as applicationId here, but they are
    // different things: namespace is compile-time only, applicationId is the
    // identity Google Play and the device use. Changing applicationId later
    // means a different app as far as any installed device is concerned.
    namespace = "kr.ac.cau.hamstermind"

    // Android 17, the current stable API. This is the level the code is
    // compiled against; it does not affect which devices can install the app,
    // `minSdk` does. Studio offers to download the platform if you lack it.
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "kr.ac.cau.hamstermind"

        // Android 8.0. Chosen over the lower levels Studio offers because
        // everything below 26 drags in desugaring and multidex for a course
        // project that no 2017 phone will ever run. Raising minSdk later is
        // cheap; lowering it means auditing every API call in the app.
        minSdk = 26

        targetSdk = 37

        versionCode = 1
        versionName = "0.1.0"

        // Androidx' runner, not the platform one. The platform runner cannot
        // run the Compose test rules.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where the API lives, read by net/ApiConfig.kt. 10.0.2.2 is the host
        // machine seen from the emulator; `localhost` would be the emulator
        // itself. The mock (`MOCK=1 npm run dev`) and the real API both listen
        // on :3000, so switching between them is a server-side change only.
        // Override without editing this file:
        //   ./gradlew installDebug -PapiBaseUrl=http://localhost:3000/
        // (a physical device behind `adb reverse tcp:3000 tcp:3000`).
        // The trailing slash is mandatory: Retrofit refuses a base URL without it.
        val apiBaseUrl = (project.findProperty("apiBaseUrl") as String?) ?: "http://10.0.2.2:3000/"
        require(apiBaseUrl.endsWith("/")) { "apiBaseUrl must end with '/', got $apiBaseUrl" }
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    buildTypes {
        release {
            // Signed with the debug key on purpose. The deliverable is an APK a
            // marker installs on an emulator, not a Play upload, and a release
            // build with no signingConfig produces `app-release-unsigned.apk`,
            // which `adb install` refuses outright. A private upload key would
            // have to be committed next to the code to be usable by the team,
            // which is worse than signing with the key every machine already
            // generates. Replace this the day the app is published.
            signingConfig = signingConfigs.getByName("debug")

            // Left off for now: R8 needs keep rules for whatever serialisation
            // the API client ends up using (EPIC-6), and a half-configured
            // shrinker fails at runtime in release only — the worst place to
            // discover it the night before a demo. Turn it on in EPIC-8 with
            // time to test an actual release build.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Kotlin's jvmTarget is NOT set separately. Under AGP 9's built-in
        // Kotlin it defaults to targetCompatibility above, so the two cannot
        // drift apart — which is the classic "Inconsistent JVM-target
        // compatibility" build failure.
    }

    buildFeatures {
        compose = true
        // Off by default since AGP 8. Needed for API_BASE_URL and for DEBUG,
        // which gates the HTTP body logging in net/.
        buildConfig = true
    }

    packaging {
        resources {
            // Several androidx test artifacts each ship a LICENSE.md, and the
            // APK packager treats duplicate paths as an error rather than
            // picking one.
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}


// Compile with JDK 17 whatever JDK is running Gradle. Without this block Gradle
// uses the JVM it was launched with, so the build depends on the machine's
// `java` on PATH — and on a Fedora box that is often a JRE, which fails with
// "Toolchain installation ... does not provide the required capabilities:
// [JAVA_COMPILER]" rather than anything mentioning Java versions.
//
// 17 is the level the Android toolchain targets. Android Studio ships its own
// JDK, newer than 17, and Gradle will happily use it to produce 17 bytecode —
// but only once it is told which level to produce.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    // viewModel() and collectAsStateWithLifecycle() in composables (#29).
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // NavHost and the back stack (#31).
    implementation(libs.androidx.navigation.compose)

    // The BOM has to come before the version-less compose artifacts; it is what
    // gives them their versions.
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // Networking (#27): see net/README.md for why each one.
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    // Card images (#39). Coil fetches over its OWN OkHttp client, never the
    // API's: the API client adds the session token, which must not reach
    // Instagram's CDN.
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    // A real HTTP server on localhost, so net/ is tested through actual
    // OkHttp + Retrofit rather than through mocks of them.
    testImplementation(libs.okhttp.mockwebserver)
    // runTest and Dispatchers.setMain, for the ViewModels.
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // debugImplementation, not implementation: the tooling artifact carries the
    // Studio preview renderer and `ui-test-manifest` adds a debug-only
    // activity. Shipping either in a release build bloats the APK for nothing.
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
