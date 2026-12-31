import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    kotlin("plugin.serialization") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
}

val appVersion = (findProperty("appVersion") as String?) ?: "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

sourceSets.main {
    kotlin.srcDirs("../core/src/main/kotlin", "../common/kotlin")
    resources.srcDir("../common/resources")
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("com.anthropic:anthropic-java:3.24.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.apache.pdfbox:pdfbox:3.0.8")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

// The Google client comes from the build's secrets, without them the settings ask for it.
val driveConf = tasks.register("driveConf") {
    val id = System.getenv("GOOGLE_CLIENT_ID").orEmpty(); val secret = System.getenv("GOOGLE_CLIENT_SECRET").orEmpty()
    val out = layout.buildDirectory.dir("drive")
    inputs.property("conf", (id + secret).hashCode())
    outputs.dir(out)
    doLast { out.get().file("drive.properties").asFile.writeText("id=${id.trim()}\nsecret=${secret.trim()}\n") }
}

tasks.processResources {
    from(driveConf)
    from("../app/src/main/assets/en.json") { into("i18n") }
}

compose.desktop {
    application {
        mainClass = "ua.monosync.desktop.MainKt"
        jvmArgs("-Dmonosync.version=$appVersion")
        // The heap stays close to what is really used: 320 MB in all instead of 800 and more.
        jvmArgs("-XX:+UseSerialGC", "-Xms32m", "-Xmx768m", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=25", "-XX:TieredStopAtLevel=1")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "MonoSync"
            packageVersion = appVersion
            description = "Облік операцій Monobank"
            vendor = "MonoSync"
            modules("java.net.http", "jdk.crypto.ec", "java.logging", "java.naming", "java.sql", "java.management", "jdk.management", "jdk.unsupported", "jdk.localedata")
            windows {
                menu = true
                iconFile.set(project.file("icon.ico"))
                shortcut = true
                perUserInstall = true
                upgradeUuid = "6b4f3e2a-9c1d-4b7e-8a55-2f0c1d9e7a31"
            }
            linux {
                packageName = "monosync"
                shortcut = true
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
        }
    }
}

tasks.register<JavaExec>("shots") {
    dependsOn("classes")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("ua.monosync.desktop.MainKt")
    args("--shots", layout.buildDirectory.dir("shots").get().asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
}
