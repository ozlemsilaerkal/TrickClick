plugins {
    id("com.android.application") version "9.5.3" apply false
    // Android Gradle eklentisi Kotlin'i kendisi getirir (2.2). Firebase'in güncel kütüphaneleri Kotlin 2.4 ile
    // derlendiği için Kotlin derleyicisinin daha yeni sürümünü burada seçiyoruz (uygulamaya ayrıca eklenmez).
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    // Firebase ayar dosyasını (app/google-services.json) okuyan eklenti; app/build.gradle.kts dosya varsa uygular
    id("com.google.gms.google-services") version "4.6.0" apply false
}

// Proje OneDrive (veya benzeri bir eşitleme) klasöründeyse derleme çıktılarını bu klasörün dışına yaz.
// OneDrive, derleme sırasında oluşan binlerce geçici dosyayı eşitlemeye çalışıp kilitliyor ve
// "Unable to delete directory ... build\intermediates" hatasıyla derleme yarıda kalıyor.
val localAppData: String? = System.getenv("LOCALAPPDATA")
if (localAppData != null && rootDir.absolutePath.contains("OneDrive", ignoreCase = true)) {
    val outside = File(localAppData, "TrickClickBuild")
    rootProject.layout.buildDirectory.set(File(outside, "root"))
    subprojects { layout.buildDirectory.set(File(outside, name)) }
}
