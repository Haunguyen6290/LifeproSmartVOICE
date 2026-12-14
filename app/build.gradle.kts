import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Mật khẩu khóa ký đọc từ local.properties (không commit): signing.storePassword / signing.keyPassword
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { this.load(it) }
}

android {
    namespace = "com.lifepro.smartvoice"
    compileSdk = 34
    signingConfigs {
        create("release") {
            storeFile = file("../release.keystore")
            storePassword = localProps.getProperty("signing.storePassword", "")
            keyAlias = localProps.getProperty("signing.keyAlias", "lifepro")
            keyPassword = localProps.getProperty("signing.keyPassword", "")
        }
    }
    defaultConfig {
        applicationId = "com.lifepro.smartvoice"
        minSdk = 28
        targetSdk = 34
        versionCode = 302
        versionName = "3.0.2"
        buildConfigField("String", "SUPABASE_URL", "\"${localProps.getProperty("supabase.url", "https://kibxnlhgdprkevqnbtfy.supabase.co")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${localProps.getProperty("supabase.key", "")}\"")
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures { viewBinding = true; buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}









