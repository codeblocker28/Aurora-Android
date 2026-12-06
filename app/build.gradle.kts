import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val buildCommit = providers.environmentVariable("GITHUB_SHA").orElse(
    providers.provider {
        runCatching {
            val process = ProcessBuilder("git", "rev-parse", "--short=12", "HEAD").directory(rootDir).start()
            process.inputStream.bufferedReader().readText().trim().takeIf { process.waitFor() == 0 && it.matches(Regex("[0-9a-fA-F]{7,40}")) } ?: "unknown"
        }.getOrDefault("unknown")
    }
)

// Optional CI-only persistent development signing. An incomplete configuration fails closed.
val auroraSigningValues = listOf("AURORA_SIGNING_STORE_FILE", "AURORA_SIGNING_STORE_PASSWORD", "AURORA_SIGNING_KEY_ALIAS", "AURORA_SIGNING_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull?.takeIf(String::isNotBlank) }
val auroraSigningConfigured = auroraSigningValues.values.all { it != null }
require(auroraSigningConfigured || auroraSigningValues.values.all { it == null }) { "Incomplete Aurora development signing configuration" }

android {
    namespace = "dev.aurora.player"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "dev.aurora.player"
        minSdk = 29
        targetSdk = 35
        versionCode = 6
        versionName = "0.3.0-rc.1"
        buildConfigField("String", "BUILD_COMMIT", "\"${buildCommit.get().take(12)}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    if (auroraSigningConfigured) {
        val persistentDebug = signingConfigs.create("auroraPersistentDebug") {
            storeFile = file(auroraSigningValues.getValue("AURORA_SIGNING_STORE_FILE")!!)
            storePassword = auroraSigningValues.getValue("AURORA_SIGNING_STORE_PASSWORD")
            keyAlias = auroraSigningValues.getValue("AURORA_SIGNING_KEY_ALIAS")
            keyPassword = auroraSigningValues.getValue("AURORA_SIGNING_KEY_PASSWORD")
        }
        buildTypes.getByName("debug").signingConfig = persistentDebug
    }

    val keystorePropertiesFile = rootProject.file("keystore.properties")
    if (keystorePropertiesFile.isFile) {
        val keystoreProperties = Properties().apply {
            keystorePropertiesFile.inputStream().use(::load)
        }
        val releaseStoreFile = keystoreProperties.getProperty("storeFile")?.takeIf(String::isNotBlank)
        val releaseStorePassword = keystoreProperties.getProperty("storePassword")?.takeIf(String::isNotBlank)
        val releaseKeyAlias = keystoreProperties.getProperty("keyAlias")?.takeIf(String::isNotBlank)
        val releaseKeyPassword = keystoreProperties.getProperty("keyPassword")?.takeIf(String::isNotBlank)
        if (releaseStoreFile != null && releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null) {
            val releaseSigning = signingConfigs.create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
            buildTypes.getByName("release").signingConfig = releaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.15" }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    // Security maintenance: avoid vulnerable transitive serialization and test crypto versions.
    implementation("com.google.guava:guava:33.8.0-android")
    testImplementation("com.google.guava:guava:33.8.0-android")
    testImplementation("org.bouncycastle:bcprov-jdk18on:1.85")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
