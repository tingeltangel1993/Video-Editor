import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Bildanalyse für Stabilisierung und Motion Tracking (reines Kotlin, ohne Android)
dependencies {
    api(project(":core:model"))
    testImplementation(libs.junit)
}
