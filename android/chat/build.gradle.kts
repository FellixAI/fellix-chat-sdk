plugins {
    id("com.android.library")
    `maven-publish`
    signing
}

val sdkVersion = providers.gradleProperty("fellix.version").get()

android {
    namespace = "ai.fellix.chat"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SDK_VERSION", "\"$sdkVersion\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    resourcePrefix = "fellix_chat_"
    testOptions { unitTests.isIncludeAndroidResources = true }
    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

kotlin {
    explicitApi()
    // An app can use the library with an older Kotlin than the one that builds it.
    coreLibrariesVersion = "2.1.21"
    compilerOptions {
        languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1
        apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1
    }
}

dependencies {
    implementation("androidx.activity:activity:1.10.1")
    implementation("androidx.core:core:1.16.0")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("com.google.android.play:integrity:1.7.0")
    // Play Integrity brings a version from before activity results.
    constraints { implementation("androidx.fragment:fragment:1.8.6") }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core:1.6.1")
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "ai.fellix"
            artifactId = "chat"
            version = sdkVersion
            pom {
                name = "Fellix Chat"
                description = "The Fellix chat inside your Android app."
                url = "https://docs.fellix.ai"
                licenses {
                    license {
                        name = "MIT"
                        url = "https://opensource.org/license/mit"
                    }
                }
                developers {
                    developer {
                        name = "Fellix Support"
                        email = "support@fellix.ai"
                        organization = "Fellix"
                        organizationUrl = "https://www.fellix.ai"
                    }
                }
                scm {
                    connection = "scm:git:https://github.com/FellixAI/fellix-chat-sdk.git"
                    developerConnection = "scm:git:ssh://git@github.com/FellixAI/fellix-chat-sdk.git"
                    url = "https://github.com/FellixAI/fellix-chat-sdk"
                }
            }
            afterEvaluate { from(components["release"]) }
        }
    }
    repositories {
        maven {
            name = "release"
            url = uri(layout.buildDirectory.dir("release-repo"))
        }
    }
}

val signingKey = providers.environmentVariable("FELLIX_SIGNING_KEY")
if (signingKey.isPresent) {
    val signingPassword = providers.environmentVariable("FELLIX_SIGNING_PASSWORD").orNull
        ?: error("FELLIX_SIGNING_KEY is set without FELLIX_SIGNING_PASSWORD")
    signing {
        useInMemoryPgpKeys(signingKey.get(), signingPassword)
        sign(publishing.publications["release"])
    }
}
