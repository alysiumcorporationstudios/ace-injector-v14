import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val envProps = Properties().apply {
    val envFile = rootProject.file(".env")
    if (envFile.exists()) {
        envFile.inputStream().use { load(it) }
    }
}

fun secretOrDefault(key: String, default: String = ""): String {
    val fromEnv = System.getenv(key)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    val fromFile = envProps.getProperty(key, "").trim().trim('"')
    return fromFile.ifEmpty { default }
}

android {
    namespace = "vpn.aceinjector.pro.by.toxicdeemodder"
    compileSdk = 36

    defaultConfig {
        applicationId = "vpn.aceinjector.pro.by.toxicdeemodder"
        minSdk = 24
        targetSdk = 36
        versionCode = 20261226
        versionName = "15.0"

        vectorDrawables {
            useSupportLibrary = true
        }

        ndk {
            abiFilters += "arm64-v8a"
        }

        val supabaseUrl = secretOrDefault("SUPABASE_URL", "https://oukmmlkobspzmkbjxect.supabase.co").replace("\"", "\\\"")
        val supabaseKey = secretOrDefault("SUPABASE_KEY", "sb_publishable_urIq5VDcwCsCPsJs33NzpQ_hf0nJT7x").replace("\"", "\\\"")
        val aspireAiUrl = secretOrDefault("ASPIRE_AI_URL", "https://deepimagix-self-trained2.hf.space/agent/stream").replace("\"", "\\\"")
        val polarCheckoutUrl = secretOrDefault("POLAR_CHECKOUT_URL", "https://buy.polar.sh/polar_cl_SuVck63UilY9gF9GoJDhKGsfVFGRea4in5Khx3TclEf").replace("\"", "\\\"")
        val polarPortalUrl = secretOrDefault("POLAR_PORTAL_URL", "https://polar.sh/alysium-corp-studio-za-inc/portal").replace("\"", "\\\"")
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_KEY", "\"$supabaseKey\"")
        buildConfigField("String", "ASPIRE_AI_URL", "\"$aspireAiUrl\"")
        buildConfigField("String", "POLAR_CHECKOUT_URL", "\"$polarCheckoutUrl\"")
        buildConfigField("String", "POLAR_PORTAL_URL", "\"$polarPortalUrl\"")
        buildConfigField("String", "UNITY_GAME_ID", "\"6143657\"")
        buildConfigField("String", "UNITY_BANNER_ID", "\"Banner_Android\"")
        buildConfigField("String", "UNITY_INTERSTITIAL_ID", "\"Interstitial_Android\"")
        buildConfigField("String", "UNITY_REWARDED_ID", "\"StateCraft\"")
        buildConfigField("boolean", "UNITY_TEST_MODE", "false")
    }

    signingConfigs {
        create("debugConfig") {
            val debugKeystore = rootProject.file("debug.keystore")
            if (!debugKeystore.exists()) {
                // Local-only debug keystore. Never commit this file.
                val generated = ProcessBuilder(
                    "keytool",
                    "-genkeypair",
                    "-noprompt",
                    "-keystore", debugKeystore.absolutePath,
                    "-storepass", "android",
                    "-alias", "androiddebugkey",
                    "-keypass", "android",
                    "-keyalg", "RSA",
                    "-keysize", "2048",
                    "-validity", "10000",
                    "-dname", "CN=Android Debug,O=Android,C=US"
                ).inheritIO().start().waitFor()
                check(generated == 0 && debugKeystore.exists()) {
                    "Unable to create local debug.keystore for signing"
                }
            }
            storeFile = debugKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += listOf("**/*.sql", "**/metadata.json", "**/GEMINI.md")
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/INDEX.LIST",
                "**/*.sql",
                "**/metadata.json",
                "**/.env",
                "**/.env.*",
                "**/GEMINI.md"
            )
        }
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.localbroadcastmanager)
    implementation(libs.google.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.browser)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.unity.ads)
    implementation(libs.mmkv.static)
    implementation(libs.gson)
    implementation(libs.zxing.core)
    implementation(libs.rootbeer)
    implementation(libs.eddsa)
    implementation(libs.jbcrypt)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
