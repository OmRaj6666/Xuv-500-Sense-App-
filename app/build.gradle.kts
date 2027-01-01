plugins { id("com.android.application"); id("org.jetbrains.kotlin.plugin.compose") }
base.archivesName.set("Xuv500Sense")
android {
    namespace = "org.opensense.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.opensense.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 33
        versionName = "2.1.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // The release key never lives in the repository. Its place and passwords come from the environment or from ~/.gradle/gradle.properties.
    fun secret(name: String) = providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull
    val keyFile = secret("XUV_KEYSTORE")
    signingConfigs {
        if (keyFile != null) create("release") { storeFile = file(keyFile); storePassword = secret("XUV_KEYSTORE_PASSWORD"); keyAlias = secret("XUV_KEY_ALIAS"); keyPassword = secret("XUV_KEY_PASSWORD") }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the key the build is signed for testing on your own phone only. The release workflow refuses to run without it.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "1200m"; it.maxParallelForks = 5; it.systemProperty("stills", rootDir.resolve("../mockups/shots").path); it.systemProperty("shots", layout.buildDirectory.dir("screens").get().asFile.path); it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") } } }
}
dependencies {
    implementation(project(":core")); implementation(project(":car3d")); implementation(project(":bluetooth"))
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Screens are drawn and pressed on the computer; no phone or emulator is needed.
    testImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    // Compose brings in an older Espresso that cannot inject input on Android 16 and later.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
