plugins { id("com.android.application") }

fun setting(name: String) = "\"${providers.gradleProperty(name).orElse("").get()}\""

android {
    namespace = "ai.fellix.chat.example"
    compileSdk = 36
    defaultConfig {
        applicationId = "ai.fellix.chat.example"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "FELLIX_KEY", setting("fellix.key"))
        buildConfigField("String", "FELLIX_HOST", setting("fellix.host"))
        buildConfigField("String", "FELLIX_JWT", setting("fellix.jwt"))
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":chat"))
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
