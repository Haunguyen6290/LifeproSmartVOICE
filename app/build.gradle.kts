import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Mật khẩu khóa ký & Supabase đọc từ local.properties (máy dev) hoặc biến môi trường (GitHub Actions)
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { this.load(it) }
}
fun cfg(prop: String, env: String, default: String = ""): String =
    (localProps.getProperty(prop)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: default)
        .replace("\r", "")
        .replace("\n", "")
        .trim()
        .removeSurrounding("\"")

android {
    namespace = "com.lifepro.smartvoice"
    compileSdk = 34
    signingConfigs {
        create("release") {
            storeFile = file("../release.keystore")
            storePassword = cfg("signing.storePassword", "KEYSTORE_PASSWORD")
            keyAlias = cfg("signing.keyAlias", "KEY_ALIAS", "lifepro")
            keyPassword = cfg("signing.keyPassword", "KEY_PASSWORD")
        }
    }
    defaultConfig {
        applicationId = "com.lifepro.smartvoice"
        minSdk = 28
        targetSdk = 34
        versionCode = 325
        versionName = "3.1.15"
        buildConfigField("String", "SUPABASE_URL", "\"${cfg("supabase.url", "SUPABASE_URL", "https://kibxnlhgdprkevqnbtfy.supabase.co")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${cfg("supabase.key", "SUPABASE_KEY")}\"")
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









