plugins {
    // Lets Gradle download a JDK 25 toolchain if one isn't installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "logbook"
