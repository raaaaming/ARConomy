plugins {
    kotlin("jvm") version "2.3.21" apply false
    id("com.google.devtools.ksp") version "2.3.7" apply false
    id("com.gradleup.shadow") version "9.0.0" apply false
}

subprojects {
    group = "kr.raaaaming"
    version = "1.0.0"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}
