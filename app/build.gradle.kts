plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.tobus"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  val ciVersionName = (project.findProperty("tobusVersionName") as? String)
    ?.trim()
    ?.removePrefix("v")
    ?.removePrefix("V")
    ?.ifBlank { null }
    ?: "1.0"
  val ciVersionCode = (project.findProperty("tobusVersionCode") as? String)
    ?.trim()
    ?.toIntOrNull()
    ?.takeIf { it > 0 }
    ?: 10000000
  val ciGithubRepo = (project.findProperty("tobusGithubRepo") as? String)
    ?.trim()
    ?.replace("\"", "")
    ?.replace("\\", "")
    ?.ifBlank { null }
    ?: "apocal26/ToBus"
  // -PtobusStore=play builds the version for Google Play: the same app without its own updater (docs/DATA_SOURCES.md, app/src/play)
  val isPlayStore = (project.findProperty("tobusStore") as? String)?.trim().equals("play", ignoreCase = true)

  defaultConfig {
    applicationId = "com.tobus"
    minSdk = 24
    targetSdk = 36
    versionCode = ciVersionCode
    versionName = ciVersionName
    buildConfigField("String", "GITHUB_REPO", "\"$ciGithubRepo\"")
    buildConfigField("boolean", "IS_PLAY_STORE", isPlayStore.toString())

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  androidResources {
    localeFilters += listOf("en", "it")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Uses AI Studio's debugConfig when rootDir/debug.keystore is present;
      // falls back to AGP's built-in auto-generated debug signingConfig on clean checkouts & CI.
      signingConfig = if (file("${rootDir}/debug.keystore").exists()) {
        signingConfigs.getByName("debugConfig")
      } else {
        signingConfigs.getByName("debug")
      }
    }
  }
  if (isPlayStore) {
    listOf("debug", "release").forEach { type ->
      sourceSets.getByName(type) {
        manifest.srcFile("src/play/AndroidManifest.xml")
        res.srcDir("src/play/res")
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
      val robolectricRepoUrl = providers.gradleProperty("robolectricRepoUrl")
        .orElse(providers.environmentVariable("ROBOLECTRIC_DEPENDENCY_REPO_URL"))
        .map { it.trim() }
        .orNull
        ?.ifBlank { null }
      val robolectricRepoId = providers.gradleProperty("robolectricRepoId")
        .orElse(providers.environmentVariable("ROBOLECTRIC_DEPENDENCY_REPO_ID"))
        .map { it.trim() }
        .orNull
        ?.ifBlank { null }
      all { test ->
        if (robolectricRepoUrl != null) {
          test.systemProperty("robolectric.dependency.repo.url", robolectricRepoUrl)
        }
        if (robolectricRepoId != null) {
          test.systemProperty("robolectric.dependency.repo.id", robolectricRepoId)
        }
      }
    }
  }
  // Opt-in per-ABI APK splits used exclusively by the GitHub Release workflow (-PtobusAbiSplits=true).
  // Keeps local debug/release builds and default APK output paths 100% unchanged.
  val enableAbiSplits = (project.findProperty("tobusAbiSplits") as? String)
    ?.equals("true", ignoreCase = true) == true
  if (enableAbiSplits) {
    splits {
      abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a")
        isUniversalApk = true
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.zxing.core)
  implementation(libs.maplibre.android.opengl)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
