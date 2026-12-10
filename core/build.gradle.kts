import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Lo que la app de Android y la de escritorio comparten: sin nada de Android.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
}

dependencies {
    // Android ya trae org.json; el escritorio la agrega por su cuenta.
    compileOnly(libs.org.json)
    api(libs.anthropic.java)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
