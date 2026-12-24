plugins {
  alias(libs.plugins.android.library)
}
android {
  namespace = "com.rayan.walletcore"
  compileSdk { version = release(37) }
  defaultConfig { minSdk = 24 }
}
dependencies {
  api("org.bouncycastle:bcprov-jdk18on:1.78.1")
}
