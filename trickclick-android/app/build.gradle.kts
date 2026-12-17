plugins {
    id("com.android.application")
}

android {
    namespace = "com.quadcore.trickclick"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.quadcore.trickclick"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // Birim testleri (bilgisayarda çalışır, emülatör gerekmez)
    testImplementation("junit:junit:4.13.2")
    // Android'in kendi org.json sürümü: testlerde de anahtar sırası telefondaki gibi korunur
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
}
