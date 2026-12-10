plugins {
    kotlin("jvm") version "1.9.24"
    application
}

group = "com.nexlauncher"
version = "0.3.0"

repositories {
    mavenCentral()
}

dependencies {
    // Deliberately no runtime dependencies: HTTP, JSON, hashing and threading all use
    // the JDK. That keeps the download small and the startup instant on Windows.
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "17"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("com.nexlauncher.pc.MainKt")
}

tasks.jar {
    manifest {
        attributes(
            "Main-Class" to "com.nexlauncher.pc.MainKt",
            "Implementation-Title" to "NexLauncher PC",
            "Implementation-Version" to version
        )
    }
}

tasks.test {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = false
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
