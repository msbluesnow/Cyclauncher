plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.msbs.cyclauncher"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.msbs.cyclauncher"
        minSdk = 24
        targetSdk = 36
        versionCode = 32
        versionName = "v1.4.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
        }
    }

    dependenciesInfo {
        // Disable dependency metadata in APK — required by F-Droid
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

androidComponents {
    onVariants { variant ->
        val versionCode = variant.outputs.map { it.versionCode.get() }.firstOrNull()
            ?: android.defaultConfig.versionCode
        variant.outputs.forEach { output ->
            output.outputFileName.set("Cyclauncher-${versionCode}.apk")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.profileinstaller)

    implementation(libs.coil.compose)
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    failOnNoDiscoveredTests.set(false)
    outputs.upToDateWhen { false }
    doLast {
        val testTask = this as org.gradle.api.tasks.testing.Test
        val contractTests = listOf(
            "dev/msbs/cyclauncher/WinterSeasonTestKt.class" to "dev.msbs.cyclauncher.WinterSeasonTestKt",
            "dev/msbs/cyclauncher/BackupSettingsTestKt.class" to "dev.msbs.cyclauncher.BackupSettingsTestKt",
            "dev/msbs/cyclauncher/ImportPreviewTestKt.class" to "dev.msbs.cyclauncher.ImportPreviewTestKt",
            "dev/msbs/cyclauncher/HighlightSwipeTestKt.class" to "dev.msbs.cyclauncher.HighlightSwipeTestKt",
            "dev/msbs/cyclauncher/IconPrewarmTestKt.class" to "dev.msbs.cyclauncher.IconPrewarmTestKt",
            "dev/msbs/cyclauncher/WheelGlowTestKt.class" to "dev.msbs.cyclauncher.WheelGlowTestKt",
            "dev/msbs/cyclauncher/WidgetCatalogTestKt.class" to "dev.msbs.cyclauncher.WidgetCatalogTestKt",
            "dev/msbs/cyclauncher/WidgetPolicyTestKt.class" to "dev.msbs.cyclauncher.WidgetPolicyTestKt",
            "dev/msbs/cyclauncher/ShortcutContractsTestKt.class" to "dev.msbs.cyclauncher.ShortcutContractsTestKt",
            "dev/msbs/cyclauncher/IconPackStatePolicyTestKt.class" to "dev.msbs.cyclauncher.IconPackStatePolicyTestKt"
        )
        val javaExecutable = testTask.javaLauncher.get().executablePath.asFile.absolutePath
        for ((classRelPath, mainClass) in contractTests) {
            val hasClass = testTask.testClassesDirs.files.any { dir ->
                dir.resolve(classRelPath).isFile
            }
            if (hasClass) {
                val process = ProcessBuilder(
                    javaExecutable,
                    "-ea",
                    "-cp",
                    testTask.classpath.asPath,
                    mainClass
                )
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().use { it.readText() }
                if (output.isNotEmpty()) {
                    print(output)
                }
                val exitCode = process.waitFor()
                if (exitCode != 0) {
                    throw org.gradle.api.GradleException(
                        "$mainClass failed with exit code $exitCode"
                    )
                }
            }
        }
    }
}
