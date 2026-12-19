import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuiltArtifactsLoader
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val versionFile = rootProject.file("version.json")
if (!versionFile.exists()) {
  throw GradleException("Missing required version.json at ${versionFile.absolutePath}")
}
val versionJsonText = versionFile.readText()
val parsedVersionMatch = Regex("\"version\"\\s*:\\s*\"([^\"]+)\"").find(versionJsonText)
  ?: throw GradleException("version.json must contain a string field \"version\", e.g. { \"version\": \"26.06.26.0\" }")
val rawVersionString = parsedVersionMatch.groupValues[1].trim()
val lastDotIndex = rawVersionString.lastIndexOf('.')
if (lastDotIndex <= 0 || lastDotIndex == rawVersionString.lastIndex) {
  throw GradleException("Invalid version format '$rawVersionString' in version.json; expected fixed prefix + integer build number (e.g. 26.06.26.0)")
}
val fixedVersionPrefix = rawVersionString.substring(0, lastDotIndex)
val storedBuildNumber = rawVersionString.substring(lastDotIndex + 1).toIntOrNull()
  ?: throw GradleException("Last segment of version '$rawVersionString' must be an integer")

val apkExportDir = rootProject.file("APK")
val versionApkRegex = Regex("^PlanSketch ${Regex.escape(fixedVersionPrefix)}\\.(\\d+)\\.apk$")
val maxExistingApkBuildNumber = apkExportDir.listFiles()
  ?.mapNotNull { file ->
    versionApkRegex.matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()
  }
  ?.maxOrNull()

val requestedTaskNames = gradle.startParameter.taskNames.map { it.substringAfterLast(':').lowercase() }
val isApkBuildInvocation = !gradle.startParameter.isDryRun && requestedTaskNames.any { taskName ->
  taskName == "build" ||
    taskName.startsWith("assemble") ||
    taskName.startsWith("package") ||
    taskName.startsWith("bundle") ||
    taskName.startsWith("export")
}

val resolvedBuildNumber = if (isApkBuildInvocation && maxExistingApkBuildNumber != null && storedBuildNumber <= maxExistingApkBuildNumber) {
  maxExistingApkBuildNumber + 1
} else {
  storedBuildNumber
}
val resolvedVersionName = "$fixedVersionPrefix.$resolvedBuildNumber"
val resolvedVersionCode = resolvedBuildNumber + 1

abstract class ExportVersionedApkTask : DefaultTask() {
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val apkFolder: DirectoryProperty

  @get:Internal
  abstract val builtArtifactsLoader: Property<BuiltArtifactsLoader>

  @get:OutputFile
  abstract val targetApkFile: RegularFileProperty

  @get:Internal
  abstract val versionJsonFile: RegularFileProperty

  @get:Internal
  abstract val versionString: Property<String>

  @TaskAction
  fun exportApk() {
    val destination = targetApkFile.get().asFile
    val exportDir = destination.parentFile
    if (!destination.exists()) {
      val builtArtifacts = builtArtifactsLoader.get().load(apkFolder.get())
        ?: throw GradleException("No built APK found in ${apkFolder.get().asFile.absolutePath}")
      val sourceApk = builtArtifacts.elements.firstOrNull()?.outputFile?.let(::File)
        ?: throw GradleException("Built APK artifact list is empty.")
      exportDir?.mkdirs()
      sourceApk.copyTo(destination, overwrite = false)
      logger.lifecycle("Exported PlanSketch APK to ${destination.absolutePath}")
    } else {
      logger.lifecycle("PlanSketch APK already exists at ${destination.absolutePath}; keeping existing file intact.")
    }

    val targetVersionText = "{\n  \"version\": \"${versionString.get()}\"\n}\n"
    val vFile = versionJsonFile.get().asFile
    if (!vFile.exists() || vFile.readText() != targetVersionText) {
      vFile.writeText(targetVersionText)
    }

    // Retain only the latest APK and the one immediately before it; delete older versions.
    if (exportDir != null && exportDir.isDirectory) {
      val apkPattern = Regex("^PlanSketch .+\\.(\\d+)\\.apk$")
      val versionedApks = exportDir.listFiles()
        ?.mapNotNull { file ->
          val match = apkPattern.matchEntire(file.name) ?: return@mapNotNull null
          val buildNum = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
          file to buildNum
        }
        ?.sortedByDescending { it.second }
        ?: emptyList()

      versionedApks.drop(2).forEach { (oldFile, _) ->
        if (oldFile.absolutePath != destination.absolutePath && oldFile.delete()) {
          logger.lifecycle("Deleted older APK ${oldFile.name} (keeping latest 2 versions).")
        }
      }
    }
  }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.plansketch.vktmrx"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName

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

androidComponents {
  onVariants { variant ->
    val capName = variant.name.replaceFirstChar { it.uppercase() }
    val exportTask = tasks.register<ExportVersionedApkTask>("export${capName}Apk") {
      group = "distribution"
      description = "Exports the built ${variant.name} APK to /APK/PlanSketch $resolvedVersionName.apk without overwriting prior builds."
      apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
      builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
      targetApkFile.set(rootProject.layout.projectDirectory.file("APK/PlanSketch $resolvedVersionName.apk"))
      versionJsonFile.set(rootProject.layout.projectDirectory.file("version.json"))
      versionString.set(resolvedVersionName)
    }
    tasks.matching { it.name == "assemble$capName" }.configureEach {
      finalizedBy(exportTask)
    }
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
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
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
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
  "ksp"(libs.moshi.kotlin.codegen)
}
