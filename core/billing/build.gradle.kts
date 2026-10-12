plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.bbdyno.hyroxsim.core.billing"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
}

dependencies {
    api(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // billing-ktx 9.x 는 Kotlin 2.3 메타데이터로 빌드돼 이 프로젝트의 Kotlin 2.0 컴파일러가 읽지
    // 못한다. 같은 버전의 본체(자바) 아티팩트를 쓰고 코루틴 래핑은 PlayBillingGateway 가 직접 한다.
    implementation(libs.play.billing)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
