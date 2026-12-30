import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "ua.monosync"
    compileSdk = 35

    defaultConfig {
        applicationId = "ua.monosync.app"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("boolean", "SMOKE", "false")
    }

    val keystore = System.getenv("MONOSYNC_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = env("MONOSYNC_KEYSTORE_PASSWORD") ?: "monosync"
                keyAlias = env("MONOSYNC_KEY_ALIAS") ?: "monosync"
                keyPassword = env("MONOSYNC_KEY_PASSWORD") ?: storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        // Minified like release, talks to a fake AI server; only for the emulator test.
        create("smoke") {
            initWith(getByName("release"))
            applicationIdSuffix = ".smoke"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("boolean", "SMOKE", "true")
        }
    }

    sourceSets.getByName("main").kotlin.srcDir("../common/kotlin")
    sourceSets.getByName("main").resources.srcDir("../common/resources")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
        it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1,DEPENDENCIES,LICENSE*,NOTICE*,INDEX.LIST}"
        // The NPU drivers load these libraries by path.
        jniLibs.useLegacyPackaging = true
        jniLibs.pickFirsts += "**/arm64-v8a/libLiteRt.so"
        jniLibs.excludes += listOf("Prepare", "Gpu", "Dsp", "V73", "V75").flatMap { listOf("**/libQnn$it*.so", "**/libQnnHtp$it*.so") } + "**/libLiteRtCompilerPlugin*.so" + "**/armeabi-v7a/libLiteRt*.so"
        resources.excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
}

// Licences of the on-device AI are taken from its libraries.
val aiLibs by configurations.creating { isTransitive = false }

abstract class Licenses : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val libs: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction fun run() {
        val dir = out.get().dir("licenses").asFile.apply { deleteRecursively(); mkdirs() }
        libs.files.sortedBy { it.name }.forEach { aar ->
            ZipFile(aar).use { zip ->
                val text = listOf("LICENSE", "THIRD_PARTY_NOTICE.txt", "NOTICE.txt").mapNotNull { zip.getEntry(it) }
                    .joinToString("\n\n") { e -> zip.getInputStream(e).bufferedReader().use { it.readText() } }
                if (text.isNotBlank()) dir.resolve(aar.nameWithoutExtension + ".txt").writeText(text)
            }
        }
    }
}
val licenses by tasks.registering(Licenses::class) { libs.from(aiLibs) }
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(licenses, Licenses::out) }

// The on-device AI on x86 is only for the emulator test.
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { it.packaging.jniLibs.excludes.add("**/x86_64/lib*[lL]ite*.so") }
androidComponents.onVariants(androidComponents.selector().withBuildType("smoke")) { it.packaging.jniLibs.pickFirsts.add("**/x86_64/libLiteRt.so") }

// The newer library is only for running: this compiler cannot inline from it.
configurations.configureEach { if (name.endsWith("CompileClasspath")) resolutionStrategy.force("org.jetbrains.kotlin:kotlin-stdlib:2.1.0") }

kotlin {
    // LiteRT-LM is compiled by a newer Kotlin.
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17); freeCompilerArgs.add("-Xskip-metadata-version-check") }
}

dependencies {
    implementation(project(":core"))
    listOf(
        "com.google.ai.edge.litertlm:litertlm-android:0.21.0", "com.google.ai.edge.litert:litert-npu-runtime-google-tensor:2.5.0",
        "com.google.ai.edge.litert:litert-npu-runtime-qualcomm:2.5.0", "com.qualcomm.qti:qnn-runtime:2.50.0",
    ).forEach { aiLibs("$it@aar") }

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")

    implementation("com.google.android.gms:play-services-auth:21.6.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.anthropic:anthropic-java:3.24.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0") { exclude("com.google.ai.edge.litert", "litert-api") }
    implementation("com.google.ai.edge.litert:litert-npu-runtime-google-tensor:2.5.0")
    implementation("com.google.ai.edge.litert:litert-npu-runtime-qualcomm:2.5.0")
    implementation("com.qualcomm.qti:qnn-runtime:2.50.0")
}
