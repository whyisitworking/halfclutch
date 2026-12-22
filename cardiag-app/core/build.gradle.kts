// Plain Kotlin: no Android here, so all of it is tested on the computer.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

// RequestTest and GuardCasesTest read the firmware's shared lists; a change to them reruns the tests.
tasks.test { inputs.dir("../../firmware/tests/shared").withPropertyName("firmwareShared") }
