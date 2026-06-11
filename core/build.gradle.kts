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
    compileOnly(rootProject.files("libs/arc-core-1.0.0.jar"))
    ksp(rootProject.files("libs/arc-ksp-1.0.0.jar"))
    implementation(project(":api"))

    // ARCPosed 가 제공하는 SqliteStorageService 타입 참조용.
    // arcposed 가 export 한 kr.arcadia.arcposed.service 패키지를 경계 너머에서 쓰려면
    // 컴파일 타임에 해당 jar 의 타입이 보여야 한다. 런타임엔 호스트가 arcposed 모듈로 제공.
    compileOnly(rootProject.files("libs/ARCPosed-1.0.0.jar"))

    // Exposed: 테이블/DSL 타입(컴파일 체크·자동완성)만 필요. 런타임은 arcposed 가 libraries 로 가져온다.
    // 셰이딩 금지 → compileOnly.
    compileOnly("org.jetbrains.exposed:exposed-core:1.3.0")
    compileOnly("org.jetbrains.exposed:exposed-jdbc:1.3.0")
}

tasks.shadowJar {
    archiveBaseName.set("ARConomy")
    archiveClassifier.set("")
    dependencies {
        // 자체 :api 만 포함. sqlite-jdbc / Exposed 는 더 이상 번들하지 않는다
        // (arcposed 모듈이 런타임에 제공).
        include(project(":api"))
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

// Disable the plain jar task so only shadow jar is produced
tasks.jar {
    enabled = false
}
