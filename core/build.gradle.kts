import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Module Kotlin/JVM pur : logique de décision, sans aucune dépendance Android,
// testable avec de simples tests unitaires sur des arbres d'écran enregistrés.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
