plugins { id("com.android.application") }
val ks = file("../../System/Configuration/dmc-release.jks")
val ksPass = file("../../System/Configuration/dmc-release.pass")
android {
    namespace = "de.dmc.tvos"
    compileSdk = 35
    defaultConfig { applicationId = "de.dmc.tvos.launcher"; minSdk = 29; targetSdk = 35; versionCode = 7; versionName = "1.4" }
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
// Die Android-App der Fernbedienung wird mitgebaut und vom Webserver zum Herunterladen angeboten.
val remoteApk = tasks.register<Copy>("remoteApk") {
    dependsOn(":DMCRemote:assembleRelease")
    from(project(":DMCRemote").layout.buildDirectory.file("outputs/apk/release/DMCRemote-release.apk")) { rename { "DMC-Remote.apk" } }
    into(layout.projectDirectory.dir("src/main/assets/remote"))
}
tasks.named("preBuild") { dependsOn(remoteApk) }
dependencies {
    implementation(project(":Common"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
