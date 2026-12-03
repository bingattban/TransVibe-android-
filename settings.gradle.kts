pluginManagement {
  repositories {
    // Google supplies AGP; the plugin portal resolves Android's marker.
    // KSP alone is mapped below to the published Maven Central module.
    gradlePluginPortal()
    google()
    mavenCentral()
  }
  resolutionStrategy {
    eachPlugin {
      if (requested.id.id == "com.google.devtools.ksp") {
        useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:${requested.version}")
      }
    }
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // Maven Central repeatedly returned HTTP 429 for Commons Compress in
    // the signed APK job even after bounded retries. Use Google's public
    // Central mirror exclusively for this dependency family and POM parents.
    // Do not redirect AndroidX, Kotlin, KSP or unrelated dependencies.
    exclusiveContent {
      forRepository {
        maven {
          name = "GoogleCentralCommonsMirror"
          url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
      }
      filter {
        includeModule("org.apache.commons", "commons-compress")
        includeModule("org.apache.commons", "commons-lang3")
        includeModule("org.apache.commons", "commons-parent")
        includeModule("commons-io", "commons-io")
        includeModule("commons-codec", "commons-codec")
        includeModule("org.apache", "apache")
        includeModule("org.junit", "junit-bom")
      }
    }
    mavenCentral()
    flatDir { dirs("app/libs") }
  }
}

rootProject.name = "TransVibe"

include(":app")
