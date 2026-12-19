import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

android {
    namespace = "info.rando.refuges"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.bocalpol.kataphygiotaku"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
        // Dépôt GitHub où sont publiées les versions (vérification des mises à jour)
        buildConfigField("String", "DEPOT_GITHUB", "\"${providers.gradleProperty("depotGithub").getOrElse("bocal-pol/kataphygiotaku")}\"")
    }

    // Clé de signature : keystore.properties (local, jamais versionné) ou variables d'environnement (CI)
    val cle = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun valeur(prop: String, env: String): String? = cle.getProperty(prop) ?: System.getenv(env)
    val fichierCle = valeur("storeFile", "KEYSTORE_FILE")

    signingConfigs {
        if (fichierCle != null) create("publication") {
            storeFile = file(fichierCle)
            storePassword = valeur("storePassword", "KEYSTORE_PASSWORD")
            keyAlias = valeur("keyAlias", "KEY_ALIAS")
            keyPassword = valeur("keyPassword", "KEY_PASSWORD")
        }
    }

    // Deux distributions : GitHub (vérifie les nouvelles versions) et Play Store (mises à jour par Google Play uniquement)
    flavorDimensions += "distribution"
    productFlavors {
        create("github") { dimension = "distribution"; buildConfigField("Boolean", "MAJ_GITHUB", "true") }
        create("play") { dimension = "distribution"; buildConfigField("Boolean", "MAJ_GITHUB", "false") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (fichierCle != null) signingConfigs.getByName("publication") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("io.coil-kt:coil-compose:2.7.0")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Captures Play Store : ./gradlew testDebugUnitTest -Pstore
tasks.withType<Test>().configureEach {
    systemProperty("store", if (project.hasProperty("store")) "true" else "false")
}

// Les tests JVM (Paparazzi) ont besoin des classes du JDK (java.awt, javax.imageio)
tasks.matching { it.name.matches(Regex("compile.*DebugUnitTestKotlin")) }.configureEach {
    (this as org.jetbrains.kotlin.gradle.tasks.KotlinCompile).compilerOptions.noJdk.set(false)
}
