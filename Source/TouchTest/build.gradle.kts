// Testziel fuer den GameMapper im Emulator. Gehoert nicht zum Update und kommt nicht auf die Switch.
plugins { id("com.android.application") }
android {
    namespace = "de.dmc.touchtest"
    compileSdk = 35
    defaultConfig { applicationId = "de.dmc.touchtest"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
