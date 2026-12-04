plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "ir.arnika.fintoagent"
    compileSdk = 36
    defaultConfig { applicationId = "ir.arnika.fintoagent"; minSdk = 26; targetSdk = 36; versionCode = 2; versionName = "0.2.0-pilot" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }

dependencies { testImplementation("junit:junit:4.13.2") }
