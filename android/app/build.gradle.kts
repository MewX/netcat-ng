import com.android.build.api.variant.impl.VariantOutputImpl
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    jacoco
}

android {
    namespace = "org.mewx.nc"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "org.mewx.nc"
        minSdk = 24
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        localeFilters += listOf("en", "ja", "zh-rCN", "zh-rTW", "es", "pt-rBR", "ru", "de", "fr")
    }

    // Connected devices with an Android Work Profile (User 10) will otherwise install Debug APKs
    // into BOTH Personal (User 0) and Work profiles during Gradle install* tasks. Enforce User 0.
    installation {
        installOptions.addAll(listOf("--user", "0"))
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_FOSS_FLAVOR", "false")
        }
        create("foss") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_FOSS_FLAVOR", "true")
        }
    }

    val releaseKeystorePath = System.getenv("NETCAT_KEYSTORE_PATH")
    val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() && file(releaseKeystorePath).isFile

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = System.getenv("NETCAT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NETCAT_KEY_ALIAS")
                keyPassword = System.getenv("NETCAT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo {
                include = false
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
            }
        }
        debug {
            isMinifyEnabled = false
            enableUnitTestCoverage = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    dependenciesInfo {
        // Strip Google-encrypted DEPENDENCY_INFO_BLOCK from APKs (required for F-Droid
        // reproducible builds), while keeping Google Play AAB bundle metadata untouched.
        includeInApk = false
        includeInBundle = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.maxHeapSize = "2048m"
                it.extensions.configure(JacocoTaskExtension::class.java) {
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val flavorName = variant.flavorName.orEmpty()
        val prefix = if (flavorName.isNotEmpty()) {
            "netcat-ng-$flavorName-${variant.buildType}"
        } else {
            "netcat-ng-${variant.buildType}"
        }
        variant.outputs.forEach { output ->
            val versionName = output.versionName.orNull
            val versionCode = output.versionCode.orNull
            if (versionName != null && versionCode != null) {
                val cleanVersion = if (flavorName.isNotEmpty()) {
                    versionName.removeSuffix("-$flavorName")
                } else {
                    versionName
                }
                (output as? VariantOutputImpl)?.outputFileName?.set(
                    "$prefix.v$cleanVersion.$versionCode.apk"
                )
            }
        }
    }
}

dependencies {
    implementation(project(":core:netcat"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    // Strictly isolated to the `play` flavor so `foss` stays 100% pure open-source (zero Play SDKs).
    "playImplementation"(libs.google.play.review)
    "playImplementation"(libs.google.play.review.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material.icons.extended)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(testFixtures(project(":core:netcat")))
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

jacoco {
    toolVersion = "0.8.12"
}

private val jacocoGeneratedExcludes = listOf(
    "**/R.class",
    "**/R\$*.class",
    "**/BuildConfig.*",
    "**/Manifest*.*",
    "**/*_Impl*.*",
    "**/*\$\$serializer*.*",
    "**/ComposableSingletons\$*.*",
    "**/*\$Lambda\$*.*",
    "**/*\$inlined\$*.*"
)

tasks.register<JacocoReport>("jacocoFossDebugUnitTestReport") {
    dependsOn("testFossDebugUnitTest")
    group = "verification"
    description = "Generates JaCoCo XML/HTML coverage for :app fossDebug JVM unit tests."
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
    classDirectories.setFrom(
        files(
            fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/fossDebug/compileFossDebugKotlin/classes")) {
                exclude(jacocoGeneratedExcludes)
            },
            fileTree(layout.buildDirectory.dir("intermediates/javac/fossDebug/compileFossDebugJavaWithJavac/classes")) {
                exclude(jacocoGeneratedExcludes)
            }
        )
    )
    sourceDirectories.setFrom(files("src/main/kotlin", "src/foss/kotlin"))
    executionData.setFrom(
        fileTree(layout.buildDirectory) {
            include("outputs/unit_test_code_coverage/fossDebugUnitTest/**/*.exec")
        }
    )
}
