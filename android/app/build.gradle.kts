import java.util.Properties
import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProperties = Properties().apply {
    val propertiesFile = rootProject.file("local.properties")
    if (propertiesFile.isFile) {
        propertiesFile.inputStream().use { load(it) }
    }
}
fun configuredUrl(value: String, property: String): String {
    val normalized = value.trim().trimEnd('/') + "/"
    val uri = URI(normalized)
    require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) {
        "$property must be a valid HTTP(S) URL."
    }
    return normalized
}

android {
    namespace = "com.synapse.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.synapse.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            manifestPlaceholders["usesCleartextTraffic"] = "true"
            val url = providers.gradleProperty("developmentBackendUrl")
                .orElse(providers.gradleProperty("backendUrl"))
                .orElse(providers.environmentVariable("SYNAPSE_DEV_API_BASE_URL"))
                .orElse(providers.environmentVariable("SYNAPSE_API_BASE_URL"))
                .orElse(localProperties.getProperty("synapse.development.backend.url") ?: "https://synapse-ql9r.onrender.com/")
                .get()
                .let { configuredUrl(it, "developmentBackendUrl") }
            buildConfigField("String", "API_BASE_URL", "\"$url\"")
        }
        create("prod") {
            dimension = "environment"
            val url = providers.gradleProperty("productionBackendUrl")
                .orElse(providers.environmentVariable("SYNAPSE_PROD_API_BASE_URL"))
                .orElse(localProperties.getProperty("synapse.production.backend.url") ?: "https://api.synapse.invalid/")
                .get()
                .let { configuredUrl(it, "productionBackendUrl") }
            require(url.startsWith("https://")) {
                "productionBackendUrl must use HTTPS."
            }
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            buildConfigField("String", "API_BASE_URL", "\"$url\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
