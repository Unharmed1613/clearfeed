import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Machine-specific settings: SDK path, where the signing key and the Play bundles live.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "eu.clearfeed.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "eu.clearfeed.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // App signing key for the Play bundle. Key and password are kept outside the repo:
        // appSigning.keystoreProperties in local.properties names the file with storeFile
        // (relative to that file), passwords and alias. Without that entry release builds stay
        // unsigned and copyReleaseBundle fails.
        val releaseProps = localProperties.getProperty("appSigning.keystoreProperties")?.let { file(it) }
        if (releaseProps != null && releaseProps.exists()) {
            val p = Properties()
            releaseProps.inputStream().use { p.load(it) }
            create("release") {
                storeFile = releaseProps.resolveSibling(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release code under the debug package id, to try the app on a real phone at real speed.
        create("trial") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-trial"
            matchingFallbacks += "release"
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

    androidResources { generateLocaleConfig = true }

    // Name of the test app and sample data; never part of a release.
    sourceSets {
        // Older versions of the database, to test the way from there.
        getByName("androidTest") { assets.directories.add("schemas") }
        getByName("debug") { kotlin.directories.add("src/samples/java"); res.directories.add("src/samples/res"); manifest.srcFile("src/samples/AndroidManifest.xml") }
        getByName("trial") { kotlin.directories.add("src/samples/java"); res.directories.add("src/samples/res"); manifest.srcFile("src/samples/AndroidManifest.xml") }
    }
}

ksp {
    arg("room.generateKotlin", "true")
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    debugImplementation(libs.compose.ui.test.manifest)
    // Tests get the versions of the app, but room-testing needs a newer one than the app does.
    constraints { debugImplementation(libs.kotlinx.serialization.core) }

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.okhttp.tls)
    // Android brings its own; on the PC there is only an empty shell of it.
    testImplementation(libs.org.json)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.coroutines.test)
    androidTestImplementation(libs.room.testing)
}

// Copy the Play Store app bundle to playStore.bundleDir from local.properties, else to apk/,
// named with version name and code (clearfeed-0.1-1.aab).
val copyReleaseBundle = tasks.register<Copy>("copyReleaseBundle") {
    // Look into the file itself: an unsigned bundle of an earlier run may still lie there.
    doFirst {
        source.files.forEach { bundle ->
            val signed = ZipFile(bundle).use { zip ->
                zip.entries().asSequence().any { it.name.matches(Regex("META-INF/[^/]+\\.(RSA|EC|DSA)")) }
            }
            if (!signed) throw GradleException("Release bundle is unsigned: set appSigning.keystoreProperties")
        }
    }
    from(layout.buildDirectory.dir("outputs/bundle/release")) { include("*.aab") }
    into(localProperties.getProperty("playStore.bundleDir")?.let { file(it) } ?: rootProject.file("apk"))
    rename { "clearfeed-${android.defaultConfig.versionName}-${android.defaultConfig.versionCode}.aab" }
}
tasks.matching { it.name == "bundleRelease" }.configureEach { finalizedBy(copyReleaseBundle) }
