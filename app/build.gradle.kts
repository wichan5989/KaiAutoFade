plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "com.kaisoundgood.autofade"
 compileSdk = 35
 defaultConfig { applicationId = "com.kaisoundgood.autofade"; minSdk = 28; targetSdk = 35; versionCode = providers.gradleProperty("kaiVersionCode").orNull?.toInt() ?: 16; versionName = "1.3.1" }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
 implementation("androidx.activity:activity-compose:1.10.1")
 implementation(platform("androidx.compose:compose-bom:2025.02.00"))
 implementation("androidx.compose.material3:material3")
}

kotlin { jvmToolchain(17) }
