plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.5.0"
val appVersionCode = System.getenv("APP_VERSION_CODE")?.toIntOrNull() ?: 1
val buildBranch = (System.getenv("BUILD_BRANCH")?.takeIf { it.isNotBlank() } ?: "local").replace("\"", "\\\"")
val buildCommitSha = (System.getenv("BUILD_COMMIT_SHA")?.takeIf { it.isNotBlank() } ?: "dev").replace("\"", "\\\"")
val buildTimeUtc = (System.getenv("BUILD_TIME_UTC")?.takeIf { it.isNotBlank() } ?: "").replace("\"", "\\\"")

val generatedSideloadAssetsDir = layout.buildDirectory.dir("generated/sideloadAssets")

android {
    namespace = "com.veryinterestingcam.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.veryinterestingcam.app"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "BUILD_BRANCH", "\"$buildBranch\"")
        buildConfigField("String", "BUILD_COMMIT_SHA", "\"$buildCommitSha\"")
        buildConfigField("String", "BUILD_TIME_UTC", "\"$buildTimeUtc\"")
        buildConfigField("int", "SHELL_ABI_VERSION", "1")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("sideload") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_HOT_SWAP", "true")
            buildConfigField("boolean", "IS_PLAY_FLAVOR", "false")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_HOT_SWAP", "false")
            buildConfigField("boolean", "IS_PLAY_FLAVOR", "true")
        }
    }

    sourceSets {
        getByName("sideload") {
            assets.srcDir(generatedSideloadAssetsDir)
        }
    }

    val ksFilePath = System.getenv("KEYSTORE_FILE")
    if (!ksFilePath.isNullOrBlank() && file(ksFilePath).exists()) {
        signingConfigs {
            create("release") {
                storeFile = file(ksFilePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("KEY_ALIAS") ?: ""
                keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            // Side-by-side install with release app so branch testing never disturbs the stable app
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            // Uses production keystore when KEYSTORE_FILE is configured; falls back to debug signing so APKs are directly installable
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        textReport = true
        textOutput = layout.buildDirectory.file("reports/lint-results-debug.txt").get().asFile
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":host-api"))
    "playImplementation"(project(":payload"))

    // Shared runtime classpath kept un-minified so sideloaded InMemoryDexClassLoader payloads
    // resolve Compose, CameraX, Material3, Icons, Coroutines, and Kotlin stdlib from the Shell.
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}

val packageBuiltinPayloadDex = tasks.register<Copy>("packageBuiltinPayloadDex") {
    group = "hotswap"
    description = "Copies :payload hot-swap DEX into sideload assets/builtin-payload.dex."
    dependsOn(":payload:buildHotPayloadDex")
    from(project(":payload").layout.buildDirectory.file("outputs/hot/payload.dex"))
    into(generatedSideloadAssetsDir)
    rename { "builtin-payload.dex" }
}

tasks.matching {
    it.name == "mergeSideloadDebugAssets" ||
        it.name == "mergeSideloadReleaseAssets" ||
        it.name == "generateSideloadDebugAssets" ||
        it.name == "generateSideloadReleaseAssets"
}.configureEach {
    dependsOn(packageBuiltinPayloadDex)
}
