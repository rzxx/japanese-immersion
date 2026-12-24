plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.japaneseimmersion"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.example.japaneseimmersion"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"

        val editionApi = providers.gradleProperty("editionApiUrl").orElse("").get().trimEnd('/')
        require(editionApi.isEmpty() || editionApi.matches(Regex("https?://[A-Za-z0-9.:-]+"))) {
            "editionApiUrl must be an HTTP(S) origin, such as http://127.0.0.1:8787"
        }
        buildConfigField("String", "EDITION_API_URL", "\"$editionApi\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    bundle {
        language.enableSplit = false
    }

    sourceSets.getByName("test").resources.srcDir("../../infra/test/fixtures")
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-process:2.11.0")
    implementation("androidx.navigation3:navigation3-ui:1.2.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
