plugins {
    id("com.android.application") version "9.5.3" apply false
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
