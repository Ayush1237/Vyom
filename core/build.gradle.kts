import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin module: the command router and feature switches.
// No Android code here, so it runs fast unit tests on any computer.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
