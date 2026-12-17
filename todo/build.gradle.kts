plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.routinity.todo"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
}

dependencies {
    implementation(libs.gson)
    implementation(libs.timber)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
