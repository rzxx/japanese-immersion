plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.japaneseimmersion"
    compileSdk = 37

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
    }

    sourceSets.getByName("main").assets.directories.add("../content")
}

dependencies {
    implementation("androidx.activity:activity:1.13.0")
}
