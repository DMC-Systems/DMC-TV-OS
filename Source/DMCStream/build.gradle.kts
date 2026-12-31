plugins { id("com.android.application") }
val ks = file("../../System/Configuration/dmc-release.jks")
val ksPass = file("../../System/Configuration/dmc-release.pass")
android {
    namespace = "de.dmc.stream"
    compileSdk = 35
    defaultConfig { applicationId = "de.dmc.stream"; minSdk = 29; targetSdk = 35; versionCode = 2; versionName = "1.1" }
    buildFeatures { buildConfig = true }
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
dependencies {
    implementation(project(":Common"))
    testImplementation("junit:junit:4.13.2")
}
