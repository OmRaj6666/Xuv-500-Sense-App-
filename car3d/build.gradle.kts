plugins { id("com.android.library") }
android {
    namespace = "org.opensense.car3d"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    testImplementation(kotlin("test-junit"))
}
// Optional: -PrecordCar=<folder> writes the drawing calls so the pictures can be checked in a desktop browser.
tasks.withType<Test>().configureEach { providers.gradleProperty("recordCar").orNull?.let { systemProperty("car.record", it); outputs.upToDateWhen { false } } }
