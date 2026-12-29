plugins { id("com.android.application") }

fun setting(name: String): String {
    val value = providers.gradleProperty(name).orElse("").get()
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}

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
        buildConfigField("String", "FELLIX_PUSH_TOKEN", setting("fellix.push.token"))
        buildConfigField("String", "FELLIX_CONVERSATION", setting("fellix.conversation"))
        buildConfigField("String", "FELLIX_CONVERSATION_TEXT", setting("fellix.conversation.text"))
        buildConfigField("String", "FELLIX_ONLY_TEST", setting("fellix.only"))
        buildConfigField("String", "FELLIX_BUTTON", setting("fellix.button"))
        buildConfigField("String", "FELLIX_BUTTON_MESSAGE", setting("fellix.button.message"))
        buildConfigField("String", "FELLIX_BUTTON_QUESTION", setting("fellix.button.question"))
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
