plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9 compiles Kotlin itself (built-in Kotlin); declaring the Compose
    // compiler plugin picks the Kotlin version (must match the Compose plugin).
    alias(libs.plugins.kotlin.compose) apply false
}
