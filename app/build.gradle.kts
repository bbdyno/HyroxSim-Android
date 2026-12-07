plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.bbdyno.hyroxsim"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bbdyno.app.HyroxSim"
        minSdk = 26
        targetSdk = 36
        versionCode = 20102
        versionName = "2.1.0"
    }

    buildTypes {
        release {
            // 서명 설정은 저장소에 두지 않는다. 서명 없는 릴리스 APK/AAB 를 만들고 업로드 키로 따로 서명한다.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        jvmToolchain(17)
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:persistence"))
    implementation(project(":core:sync-garmin"))
    implementation(project(":core:sensors"))
    implementation(project(":feature:home"))
    implementation(project(":feature:active"))
    implementation(project(":feature:history"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:builder"))
    implementation(project(":feature:summary"))
    implementation(project(":feature:goalsetup"))
    implementation(project(":feature:paywall"))
    implementation(project(":feature:level"))
    implementation(project(":feature:racearchive"))
    implementation(project(":feature:plan"))
    implementation(project(":feature:venuesim"))
    implementation(project(":core:design"))
    implementation(project(":core:billing"))
    implementation(project(":core:pacedata"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.wearable)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
