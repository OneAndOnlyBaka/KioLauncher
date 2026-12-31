// SPDX-License-Identifier: GPL-3.0-or-later
import groovy.json.JsonSlurper
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.oneandonlybaka.kiolauncher"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.oneandonlybaka.kiolauncher"
        minSdk = 30
        targetSdk = 37
        versionCode = rootProject.extra["kioVersionCode"] as Int
        versionName = rootProject.extra["kioVersionName"] as String
    }

    // The release key never lives in the repository. On a developer's machine its place and passwords may come from
    // the environment; without them the release build stays unsigned. The build on GitHub never has them: there the
    // APKs are signed afterwards, in a job that runs nothing from this repository (.github/workflows/build.yml).
    val keystore = System.getenv("KIO_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("KIO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KIO_KEY_ALIAS")
                keyPassword = System.getenv("KIO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // What launcher and telephone app say to each other, compiled into both.
    sourceSets.getByName("main").kotlin.srcDir(rootProject.file("phone-api/src"))

    packaging {
        resources {
            // Duplicate metadata files shipped by the MQTT client's dependencies.
            excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        // The intercom's sound library would add 29 MB for Intel processors, which hardly any tablet has. There the launcher
        // does without the intercom (`WebRtcLine.available`); the builds for trying things out keep it, for the emulator.
        variant.packaging.jniLibs.excludes.addAll("**/x86/libjingle_peerconnection_so.so", "**/x86_64/libjingle_peerconnection_so.so")
    }
}

/** The pictures the build makes the launcher's icons from; not a library, so nothing else sees it. */
val iconPictures: Configuration by configurations.creating { isTransitive = false }

dependencies {
    iconPictures(libs.mdi.svg)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    implementation(libs.hivemq.mqtt.client)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.litert)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.rtsp)
    implementation(libs.webrtc)

    testImplementation(libs.junit)
    testImplementation(libs.snakeyaml)
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * Writes the libraries that really end up in the app (group:name:version, one per line) into an
 * asset, so the licence screen and THIRD_PARTY_LICENSES.md cannot fall behind the dependencies.
 */
abstract class ThirdPartyList : DefaultTask() {
    @get:Input
    abstract val modules: ListProperty<String>

    /** The launcher's own licence, shown in full on the licence screen. */
    @get:InputFile
    abstract val ownLicense: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        val dir = outputDir.get().asFile
        dir.mkdirs()
        dir.resolve("third_party.txt").writeText(modules.get().joinToString("\n", postfix = "\n"))
        ownLicense.get().asFile.copyTo(dir.resolve("licenses/GPL-3.0.txt").also { it.parentFile.mkdirs() }, overwrite = true)
    }
}

/**
 * Writes the Material Design Icons into one asset, a line for each: its name and the path of its picture. The logos of
 * brands stay out, see "Brand / Logo" in the list of the icons. The pictures come from Maven Central at build time, so
 * none of them lies in this repository.
 */
@CacheableTask
abstract class MdiIcons : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pictures: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        ZipFile(pictures.singleFile).use { zip ->
            fun text(entry: ZipEntry) = zip.getInputStream(entry).bufferedReader().readText()
            val entries = zip.entries().asSequence().toList()
            val list = JsonSlurper().parseText(text(entries.single { it.name.endsWith("/meta.json") })) as List<*>
            val brands = list.map { it as Map<*, *> }.filter { "Brand / Logo" in it["tags"] as List<*> }.map { it["name"] as String }.toSet()
            // Should the mark be called something else one day, the logos would slip in unnoticed.
            check(brands.size > 200 && "android" in brands) { "The logos of brands cannot be told apart any more" }
            val path = Regex(" d=\"([^\"]+)\"")
            val lines = entries.filter { it.name.endsWith(".svg") }.map { it to it.name.substringAfterLast('/').removeSuffix(".svg") }
                .filter { (_, name) -> name !in brands }
                .map { (entry, name) -> name + " " + path.findAll(text(entry)).single().groupValues[1] }
                .sorted()
            check(lines.size > 7000) { "Only ${lines.size} icons" }
            outputDir.get().asFile.resolve("icons/mdi.txt").also { it.parentFile.mkdirs() }.writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }
}

androidComponents {
    onVariants { variant ->
        val task = tasks.register<ThirdPartyList>("${variant.name}ThirdPartyList") {
            ownLicense.set(rootProject.layout.projectDirectory.file("LICENSE"))
            modules.set(
                variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map { root ->
                    val seen = LinkedHashSet<org.gradle.api.artifacts.result.ResolvedComponentResult>()
                    fun walk(component: org.gradle.api.artifacts.result.ResolvedComponentResult) {
                        if (!seen.add(component)) return
                        component.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>()
                            .forEach { walk(it.selected) }
                    }
                    walk(root)
                    seen.mapNotNull { it.moduleVersion }
                        .filter { it.group != project.group.toString() && it.name != project.name }
                        .map { "${it.group}:${it.name}:${it.version}" }
                        .distinct().sorted()
                },
            )
        }
        variant.sources.assets?.addGeneratedSourceDirectory(task, ThirdPartyList::outputDir)
        val icons = tasks.register<MdiIcons>("${variant.name}MdiIcons") { pictures.from(iconPictures) }
        variant.sources.assets?.addGeneratedSourceDirectory(icons, MdiIcons::outputDir)
        if (variant.name == "debug") tasks.withType<Test>().configureEach {
            // Several at a time; each takes about half a gigabyte.
            maxParallelForks = 3
            // A test goes through all of them.
            val made = icons.flatMap { it.outputDir.file("icons/mdi.txt") }
            inputs.file(made).withPathSensitivity(PathSensitivity.NONE)
            jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dkio.icons=${made.get().asFile}") })
        }
    }
}
