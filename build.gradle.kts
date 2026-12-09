plugins {
    kotlin("jvm") version "1.9.24"
    application
}

group = "com.nexlauncher"
version = "0.1.0"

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

// Windows app image with a real NexLauncher.exe (JDK 17+ with jpackage).
// Untested in this repository: it only runs on Windows and no Windows machine built it yet.
tasks.register<Exec>("jpackageImage") {
    description = "Build a Windows app image (NexLauncher.exe) from the installed distribution."
    group = "distribution"
    dependsOn("installDist")
    val dist = layout.buildDirectory.dir("install/nexlauncher/lib").get().asFile
    val outDir = layout.buildDirectory.dir("jpackage").get().asFile
    doFirst { outDir.deleteRecursively() }
    executable = "${System.getProperty("java.home")}/bin/jpackage"
    args(
        "--type", "app-image",
        "--name", "NexLauncher",
        "--app-version", project.version.toString(),
        "--input", dist.absolutePath,
        "--main-jar", "nexlauncher-${project.version}.jar",
        "--main-class", "com.nexlauncher.pc.MainKt",
        "--dest", outDir.absolutePath
    )
}
