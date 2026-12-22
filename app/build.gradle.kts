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

fun secretOrEmpty(key: String): String {
    val fromEnv = System.getenv(key)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    return envProps.getProperty(key, "").trim().trim('"')
}

android {
    namespace = "com.aistudio.aceinjector"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistudio.aceinjector.kqvmpz"
        minSdk = 24
        targetSdk = 36
        versionCode = 20261203
        versionName = "14.0"

        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "SUPABASE_URL", "\"${secretOrEmpty("SUPABASE_URL").replace("\"", "\\\"")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${secretOrEmpty("SUPABASE_KEY").replace("\"", "\\\"")}\"")
        buildConfigField("String", "ASPIRE_AI_URL", "\"https://deepimagix-self-trained2.hf.space/agent/stream\"")
        buildConfigField("String", "POLAR_CHECKOUT_URL", "\"https://buy.polar.sh/polar_cl_SuVck63UilY9gF9GoJDhKGsfVFGRea4in5Khx3TclEf\"")
        buildConfigField("String", "POLAR_PORTAL_URL", "\"https://polar.sh/alysium-corp-studio-za-inc/portal\"")
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.browser)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
}
