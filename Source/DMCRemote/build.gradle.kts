plugins { id("com.android.application") }
val ks = file("../../System/Configuration/dmc-release.jks")
val ksPass = file("../../System/Configuration/dmc-release.pass")
android {
    namespace = "de.dmc.remote"
    compileSdk = 35
    defaultConfig { applicationId = "de.dmc.remote"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1.0" }
    if (ks.exists()) signingConfigs.create("release") {
        storeFile = ks; storePassword = ksPass.readText().trim(); keyAlias = "dmc"; keyPassword = ksPass.readText().trim()
    }
    buildTypes { release {
        isMinifyEnabled = true; isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        signingConfig = signingConfigs.findByName("release")
    } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = true; disable += setOf("QueryAllPackagesPermission", "ExpiredTargetSdkVersion", "OldTargetApi", "GradleDependency", "SetTextI18n", "HardcodedText") }
}
