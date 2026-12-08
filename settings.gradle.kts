pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    // Termux's terminal emulator is published as an Android library only on
    // JitPack (com.github.termux.termux-app:terminal-emulator). It provides the
    // native `libtermux.so` PTY and the VT100/xterm emulator, which is what
    // makes a real interactive shell possible without PRoot.
    maven("https://jitpack.io") {
      content {
        includeGroupByRegex("com\\.github\\.termux.*")
      }
    }
  }
}

rootProject.name = "ATON CODE"

include(":app")
