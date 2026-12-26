plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}
android {
    namespace = "io.github.yukitoketekita.luma"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.yukitoketekita.luma.stable"
        minSdk = 29
        targetSdk = 35
        versionCode = 104
        versionName = "1.0.4"
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".actions"
            versionNameSuffix = "-actions"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
