import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.dayline.app"
    compileSdk {
        // Android 17 (API 37) minor release 1; dependencies require compileSdk >= 37.1.
        version =
            release(37) {
                minorApiLevel = 1
            }
    }

    defaultConfig {
        applicationId = "com.dayline.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release code, debug-signed and profileable, installed beside the real app so profiling never touches its data.
        create("profiling") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".profiling"
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true // The Settings screen shows VERSION_NAME.
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // aapt2 only resolves adaptive icons from mipmap-anydpi-v26, even though minSdk is 26.
        disable += "ObsoleteSdkInt"
        // Would fail the build whenever upstream publishes anything (and flags the deliberately pinned
        // detekt compose rules); dependency bumps are done on purpose instead.
        disable += "NewerVersionAvailable"
        disable += "GradleDependency"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // Room's MigrationTestHelper reads the exported schemas from the test APK's assets.
    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

ktlint {
    android.set(true)
}

// detekt 1.23 embeds a Kotlin 2.0 compiler that throws when running on JDK 25+ (it cannot parse the
// "25.0.x" version string). So there is no detekt Gradle plugin: `detekt` runs the detekt CLI in a separate JVM
// on an already-installed JDK 22 (found via toolchain detection; never downloaded).
// Remove this once detekt supports JDK 25.
val detektCli = configurations.create("detektCli")

val detektCliRun =
    tasks.register<JavaExec>("detektCli") {
        group = "verification"
        description = "Runs detekt (with the compose rules) in a forked JDK 22 JVM."
        val reportFile = layout.buildDirectory.file("reports/detekt/detekt.txt")
        val sources = files("src/main/java", "src/test/java", "src/androidTest/java").filter { it.exists() }
        inputs.files(sources).withPropertyName("sources").skipWhenEmpty()
        inputs.file(rootProject.file("config/detekt/detekt.yml")).withPropertyName("config")
        outputs.file(reportFile)
        classpath = detektCli
        mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(22)) })
        args(
            "--input",
            sources.files.joinToString(","),
            "--config",
            rootProject.file("config/detekt/detekt.yml").absolutePath,
            "--build-upon-default-config",
            "--jvm-target",
            "17",
            "--report",
            "txt:${reportFile.get().asFile.absolutePath}",
        )
    }

tasks.register("detekt") {
    group = "verification"
    description = "Runs detekt."
    dependsOn(detektCliRun)
}

// The detekt plugin used to hook itself into `check`.
tasks.named("check") {
    dependsOn("detekt")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive) // currentWindowAdaptiveInfo: the window size classes.
    implementation(libs.androidx.window) // WindowInfoTracker: where the fold is.
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process) // ProcessLifecycleOwner: the app lock's background/foreground.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    detektCli(libs.detekt.cli)
    detektCli(libs.detekt.compose.rules)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.room.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.glance.appwidget.testing)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.window.testing)
}
