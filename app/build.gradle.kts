plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fmessage"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "app.fmessage"
        minSdk = 26
        targetSdk = 35
        // нумерация версий по решению заказчика: 1.4, 1.5…; versionCode продолжает счёт, иначе APK не поставится поверх 3.4 (code 21)
        versionCode = 23
        versionName = "1.5"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // картинки и звуки подарков (gifts/logo, gifts/sounds) попадают в assets без копирования файлов
    sourceSets {
        getByName("main") {
            assets.srcDir("../gifts")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    // плеер: фоновое воспроизведение + уведомление с управлением (Media3)
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
}
