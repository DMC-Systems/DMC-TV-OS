plugins { id("com.android.application") }
val ks = file("../../System/Configuration/dmc-release.jks")
val ksPass = file("../../System/Configuration/dmc-release.pass")
// Kerne und Spieledatenbank erzeugt Scripts/build_retro.py. Fuer den Emulator: -PretroAbi=x86_64
val abi = (findProperty("retroAbi") as String?) ?: "arm64-v8a"
android {
    namespace = "de.dmc.retro"
    compileSdk = 35
    defaultConfig { applicationId = "de.dmc.retro"; minSdk = 29; targetSdk = 35; versionCode = 2; versionName = "0.2"; ndk { abiFilters += abi } }
    if (ks.exists()) signingConfigs.create("release") {
        storeFile = ks; storePassword = ksPass.readText().trim(); keyAlias = "dmc"; keyPassword = ksPass.readText().trim()
    }
    buildTypes { release {
        isMinifyEnabled = true; isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.pro")
        signingConfig = signingConfigs.findByName("release")
    } }
    sourceSets.getByName("main") { jniLibs.srcDir("../../Build/Retro/jni"); assets.srcDir("../../Build/Retro/assets") }
    packaging { jniLibs { useLegacyPackaging = false; keepDebugSymbols += "**/*.so" } }
    androidResources { noCompress += listOf("bin", "zip") }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = true; disable += setOf("QueryAllPackagesPermission", "ExpiredTargetSdkVersion", "OldTargetApi", "GradleDependency", "SetTextI18n", "HardcodedText", "DefaultLocale") }
}
dependencies {
    implementation(project(":Common"))
    testImplementation("junit:junit:4.13.2")
}
