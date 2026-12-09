plugins {
    id("com.android.application") version "9.4.1"
    id("com.google.gms.google-services") version "4.4.4" apply false
}

if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.thanhfaith.healthify"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.thanhfaith.healthify"
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("boolean", "LOCAL_AI", "false")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        create("localDebug") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".local"
            versionNameSuffix = "-local"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "LOCAL_AI", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

configurations.configureEach {
    if (name.startsWith("localDebug", ignoreCase = true)) {
        exclude(group = "com.google.firebase", module = "firebase-iid")
    }
}

dependencies {
    constraints {
        implementation("androidx.fragment:fragment:1.5.4") {
            because("the older transitive Fragment does not support the Activity Result API")
        }
    }
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.firebase:firebase-auth:24.0.1")
    implementation("com.google.firebase:firebase-functions:22.1.0")
    implementation("androidx.room:room-runtime:2.8.4")
    annotationProcessor("androidx.room:room-compiler:2.8.4")
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
}
