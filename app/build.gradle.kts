import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "aton.codes"
    minSdk = 26
    // Deliberately pinned at 28, exactly like Termux and AntiGem.
    // Android 10+ (SELinux W^X, commit 0dd738d8) gives any app with
    // targetSdk >= 29 the plain `untrusted_app` domain, which has no
    // `execute_no_trans` on `app_data_file`: execve() of the relocated
    // Termux binaries under /data/data/aton.codes/files/usr/bin fails with
    // "Permission denied", so bash/apt cannot start. targetSdk 26..28 maps
    // to the `untrusted_app_27` domain, which still has that permission.
    // Android 14+ requires a minimum targetSdk of 23, so 28 installs fine.
    // Cost: cannot be published on Google Play (it is already excluded by
    // the MANAGE_EXTERNAL_STORAGE policy) and Android 14+ shows a one-time
    // "built for an older version of Android" warning.
    targetSdk = 28
    versionCode = 1
    versionName = "1.0.0"

    // BUILD_PROFILE=arm32-slim (set by .github/workflows/android-debug-build.yml)
    // limits the APK to armeabi-v7a. The default build ships three ABIs plus the
    // PRoot/Debian runtime and lands around 146 MB; over a slow mobile link that
    // download truncates and the APK arrives corrupt ("invalid stored block
    // lengths"), which is a download problem, not a build one. The slim profile
    // is for 32-bit phones that only ever need the native Termux prefix.
    //
    // Only the debug build is filtered: the release APK is signed with the
    // upload key and must stay multi-ABI for distribution.
    val buildProfile = System.getenv("BUILD_PROFILE") ?: "full"
    if (buildProfile == "arm32-slim") {
      ndk {
        abiFilters.add("armeabi-v7a")
      }
    }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  // --- In-app Linux environment -------------------------------------------
  // The only location an app may execute from on Android 10+ is
  // nativeLibraryDir, which is populated from jniLibs/. That extraction only
  // happens when legacy packaging is on; with the modern default the libraries
  // stay compressed inside the APK and execve() fails.
  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
  androidResources {
    // The Debian rootfs is a ~30 MB gzip stream that must reach the app
    // byte-for-byte. It is stored as .bin (not .gz) because AGP would
    // auto-decompress a .gz asset, and it is added to noCompress so it is not
    // re-compressed into the APK either.
    noCompress += listOf("bin")
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // Rootfs extraction happens in-process: Android answers raw fork() with
  // ENOSYS for app processes, so shelling out to tar is not an option.
  implementation(libs.commons.compress)
  implementation(libs.xz)
  // Native PTY + VT100/xterm emulator for the shell (libtermux.so via JitPack).
  implementation(libs.termux.terminal.emulator)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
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
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}
