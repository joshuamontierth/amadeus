// AGP 9 compiles Kotlin itself. Declaring the Kotlin plugin here (not applied) makes it use the
// pinned version instead of its bundled default.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
