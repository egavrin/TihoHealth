plugins { id("com.android.application") }
android {
    namespace = "app.tiho.health"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.tiho.health"
        minSdk = 36
        targetSdk = 37
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 14
        versionName = (project.findProperty("versionName") as String?) ?: "0.12.0"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { buildConfig = true }
}
dependencies {
    implementation("com.google.zxing:core:3.5.3")
    implementation("io.noties.markwon:core:4.6.2")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.work:work-runtime:2.12.0")
}
