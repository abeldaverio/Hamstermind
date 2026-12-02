// Root build file. It declares the plugins the modules use but applies none of
// them itself — the root project builds no code, so `apply false` keeps the
// plugin classes on the classpath without running them here.
//
// There is deliberately no `org.jetbrains.kotlin.android` here. Since AGP 9.0
// Kotlin support is built into the Android plugin, and applying the old plugin
// is a hard error:
//   "The 'org.jetbrains.kotlin.android' plugin is no longer required for Kotlin
//    support since AGP 9.0."
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
