import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
}

android {
    namespace = "com.myweather"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.myweather"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // local.properties에 숨겨둔 API 키를 BuildConfig로 불러오는 설정
        val localProperties = Properties()
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.exists()) {
            localPropertiesFile.inputStream().use { localProperties.load(it) }
        }
        // 기상청 단기/초단기예보 API 키
        buildConfigField("String", "KMA_API_KEY", "\"${localProperties.getProperty("KMA_API_KEY", "")}\"")
        // 에어코리아 미세먼지 API 키
        buildConfigField("String", "AIRKOREA_API_KEY", "\"${localProperties.getProperty("AIRKOREA_API_KEY", "")}\"")
        // 기상청 중기예보 API 키
        buildConfigField("String", "MID_KMA_API_KEY", "\"${localProperties.getProperty("MID_KMA_API_KEY") ?: ""}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        // BuildConfig.KMA_API_KEY 등을 코드에서 쓸 수 있게 활성화
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    // Material 3 UI 컴포넌트 (libs.versions.toml에서 1.3.1로 올려서 PullToRefreshBox 포함)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    // 네트워크 통신 & JSON 파싱 (기상청·에어코리아 API 호출용 Retrofit + Gson)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)

    // 백그라운드 주기 작업 (앱이 꺼져 있어도 1시간마다 날씨 체크하는 WorkManager)
    implementation(libs.androidx.work.runtime.ktx)

    // 홈 화면 위젯 제작용 (Jetpack Glance + 위젯용 Material 3 테마)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // 앱·백그라운드·위젯 간 최신 날씨 데이터 및 마지막 호출 시각 공유용 (DataStore)
    implementation(libs.androidx.datastore.preferences)
}