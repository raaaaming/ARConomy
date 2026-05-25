plugins {
    kotlin("jvm")
    id("com.google.devtools.ksp")
    id("com.gradleup.shadow")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly(rootProject.files("libs/arc-core-1.0.0-Beta.jar"))
    ksp(rootProject.files("libs/arc-ksp-1.0.0-Beta.jar"))
    implementation(project(":api"))
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
}

tasks.shadowJar {
    archiveBaseName.set("ARConomy")
    archiveClassifier.set("")
    dependencies {
        include(project(":api"))
        include(dependency("org.xerial:sqlite-jdbc"))
    }
    // sqlite-jdbc 는 JNI 네이티브 바이너리가 org.sqlite.core.NativeDB 를 하드코딩하므로
    // relocate 하면 JNI 심볼 불일치로 NoClassDefFoundError 가 발생한다. relocation 불가.

    // 14MB → 2MB: 서버에서 실제로 사용하는 플랫폼 3가지만 유지.
    // Linux x86_64 (대부분의 서버), Linux aarch64 (ARM 서버), Windows x86_64 (개발용)
    exclude("org/sqlite/native/FreeBSD/**")
    exclude("org/sqlite/native/Linux-Android/**")
    exclude("org/sqlite/native/Linux-Musl/**")
    exclude("org/sqlite/native/Linux/arm/**")
    exclude("org/sqlite/native/Linux/armv6/**")
    exclude("org/sqlite/native/Linux/armv7/**")
    exclude("org/sqlite/native/Linux/ppc64/**")
    exclude("org/sqlite/native/Linux/riscv64/**")
    exclude("org/sqlite/native/Linux/x86/**")
    exclude("org/sqlite/native/Mac/**")
    exclude("org/sqlite/native/Windows/aarch64/**")
    exclude("org/sqlite/native/Windows/armv7/**")
    exclude("org/sqlite/native/Windows/x86/**")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

// Disable the plain jar task so only shadow jar is produced
tasks.jar {
    enabled = false
}
