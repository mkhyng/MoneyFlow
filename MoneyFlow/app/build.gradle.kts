plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.example.moneyflow"
    compileSdk = 35
    defaultConfig { applicationId = "com.example.moneyflow"; minSdk = 26; targetSdk = 35; versionCode = 8; versionName = "3.3.0"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    signingConfigs {
        create("persistent") {
            val keyPath = providers.environmentVariable("MONEYFLOW_KEYSTORE").orNull
            if (keyPath != null) storeFile = file(keyPath)
            storePassword = providers.environmentVariable("MONEYFLOW_STORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("MONEYFLOW_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("MONEYFLOW_KEY_PASSWORD").orNull
        }
    }
    buildTypes {
        getByName("release") { signingConfig = signingConfigs.getByName("persistent") }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
}

// A missing persistent key must fail the release instead of falling back to a new debug key.
val requirePersistentSigning by tasks.registering {
    doLast {
        listOf("MONEYFLOW_KEYSTORE", "MONEYFLOW_STORE_PASSWORD", "MONEYFLOW_KEY_ALIAS", "MONEYFLOW_KEY_PASSWORD").forEach {
            check(!System.getenv(it).isNullOrBlank()) { "Missing $it. Release blocked to protect update compatibility." }
        }
        check(file(System.getenv("MONEYFLOW_KEYSTORE")).isFile) { "Persistent keystore not found" }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(requirePersistentSigning) }
