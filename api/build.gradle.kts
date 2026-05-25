plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(rootProject.files("libs/arc-core-1.0.0-Beta.jar"))
}
