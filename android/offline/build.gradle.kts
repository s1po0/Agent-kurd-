plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val stableKeystorePath = System.getenv("KURD_AGENT_KEYSTORE_PATH")
val stableKeystorePassword = System.getenv("KURD_AGENT_KEYSTORE_PASSWORD")
val stableKeyAlias = System.getenv("KURD_AGENT_KEY_ALIAS")
val useStableSigning = !stableKeystorePath.isNullOrBlank() && !stableKeystorePassword.isNullOrBlank() && !stableKeyAlias.isNullOrBlank()

android {
    namespace = "com.kurdagent.offline"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kurdagent.offline"
        minSdk = 26
        targetSdk = 28
        val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    if (useStableSigning) {
        signingConfigs.create("stable") {
            storeFile = file(stableKeystorePath!!)
            storeType = "PKCS12"
            storePassword = stableKeystorePassword!!
            keyAlias = stableKeyAlias!!
            keyPassword = stableKeystorePassword!!
        }
    }

    buildTypes.getByName("debug") {
        if (useStableSigning) signingConfig = signingConfigs.getByName("stable")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(files("../app/libs/llama-kotlin-0.3.0.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}
