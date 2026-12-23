plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    application
}

val ktor = "3.2.3"

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    implementation("io.ktor:ktor-server-core:$ktor")
    implementation("io.ktor:ktor-server-netty:$ktor")
    implementation("io.ktor:ktor-server-content-negotiation:$ktor")
    implementation("io.ktor:ktor-server-status-pages:$ktor")
    implementation("io.ktor:ktor-server-rate-limit:$ktor")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktor")
    runtimeOnly("ch.qos.logback:logback-classic:1.5.18")
    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host:$ktor")
}

application { mainClass.set("jo.saferoad.server.ApplicationKt") }

tasks.test { useJUnitPlatform() }

// So that `gradlew :server:run` finds the data folder at the repository root.
tasks.named<JavaExec>("run") { workingDir = rootDir }
