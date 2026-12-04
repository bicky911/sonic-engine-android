plugins {
    id("com.android.application")
}
android {
    namespace = "dev.bicky.sonicprobe"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.bicky.sonicprobe"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
