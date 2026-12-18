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

// Anonymise une capture du mode debug pour en faire un écran de test (voir README, « Réparer
// la détection »). Exemple :
//   ./gradlew -q :core:anonymiser --args="debug-dumps/dump-….txt core/src/test/resources/screens/nom.txt"
tasks.register<JavaExec>("anonymiser") {
    group = "kestrel"
    description = "Anonymise une capture du mode debug en écran de test"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("app.kestrel.core.tools.AnonymiserKt")
    workingDir = rootDir
}
