import java.util.Properties

plugins { id("com.android.application") }

fun setting(name: String): String {
    val value = providers.gradleProperty(name).orElse("").get()
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}

/** `-Pfellix.firebase` names a file with your Firebase app's apiKey, applicationId, projectId and gcmSenderId. */
val firebase = Properties().apply {
    providers.gradleProperty("fellix.firebase").orNull?.let { path -> file(path).inputStream().use { load(it) } }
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
        listOf("apiKey", "applicationId", "projectId", "gcmSenderId").forEach {
            buildConfigField("String", "FIREBASE_${it.uppercase()}", "\"${firebase.getProperty(it, "")}\"")
        }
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
    implementation(platform("com.google.firebase:firebase-bom:34.4.0"))
    implementation("com.google.firebase:firebase-messaging")
    debugImplementation("androidx.appcompat:appcompat:1.7.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
