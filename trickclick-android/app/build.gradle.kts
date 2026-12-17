import java.util.Properties

plugins {
    id("com.android.application")
}

// Google ile giriş Firebase Authentication üzerinden yapılır. Firebase'in ayar dosyası
// (app/google-services.json) GitHub'a yüklenmez; her geliştirici Firebase konsolundan indirip koyar.
// Dosya yoksa uygulama yine derlenir, giriş ekranı "Firebase ayarlanmadı" uyarısı gösterir.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// VirusTotal API anahtarı local.properties dosyasından okunur (bu dosya GitHub'a yüklenmez):
//     virustotal.apiKey=ANAHTARINIZ
// Anahtar yoksa uygulama yine çalışır; sadece VirusTotal kontrolü atlanır.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val vtApiKey: String = localProps.getProperty("virustotal.apiKey", "").trim()

android {
    namespace = "com.quadcore.trickclick"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.quadcore.trickclick"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "3.0"
        buildConfigField("String", "VT_API_KEY", "\"${vtApiKey.replace("\"", "")}\"")
    }

    buildFeatures {
        buildConfig = true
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

    // Google ile giriş: Firebase Authentication + Android Credential Manager (Google'ın resmi kütüphaneleri)
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")

    // Birim testleri (bilgisayarda çalışır, emülatör gerekmez)
    testImplementation("junit:junit:4.13.2")
    // Android'in kendi org.json sürümü: testlerde de anahtar sırası telefondaki gibi korunur
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
}
