plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}
android {
  namespace = "com.rayan.vault"
  compileSdk { version = release(37) }
  defaultConfig {
    applicationId = "com.rayan.vault"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"
  }
  buildFeatures { compose = true; buildConfig = true }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}
dependencies {
  implementation(project(":walletcore"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation("com.google.zxing:core:3.5.3")
  testImplementation(libs.junit)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
tasks.register("verifyNoNetworkPermissions") {
  dependsOn("processDebugMainManifest")
  doLast {
    val manifests = fileTree(layout.buildDirectory.dir("intermediates/merged_manifest")) {
      include("**/AndroidManifest.xml")
    }.files
    check(manifests.isNotEmpty()) { "Merged Vault manifest was not produced" }
    manifests.forEach { manifest ->
      val merged = manifest.readText()
      check(!merged.contains("android.permission.INTERNET")) {
        "Vault must never declare INTERNET permission: ${manifest.absolutePath}"
      }
      check(!merged.contains("android.permission.ACCESS_NETWORK_STATE")) {
        "Vault must never declare ACCESS_NETWORK_STATE permission: ${manifest.absolutePath}"
      }
    }
  }
}
