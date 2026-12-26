import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun resolveAppVersionFallback(): String {
    val appGradle = rootProject.file("app/build.gradle.kts")
    if (appGradle.isFile) {
        val m = Regex("""APP_VERSION_NAME.*\?:\s*"([^"]+)"""").find(appGradle.readText())
        if (m != null) return m.groupValues[1]
    }
    return "1.3.0"
}

val payloadVersionName = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: resolveAppVersionFallback()
val payloadVersionCode = System.getenv("APP_VERSION_CODE")?.toLongOrNull() ?: 1L
val payloadBranch = (System.getenv("BUILD_BRANCH")?.takeIf { it.isNotBlank() } ?: "local").replace("\"", "\\\"")
val payloadCommitSha = (System.getenv("BUILD_COMMIT_SHA")?.takeIf { it.isNotBlank() } ?: "dev").replace("\"", "\\\"")
val payloadBuildTimeUtc = (System.getenv("BUILD_TIME_UTC")?.takeIf { it.isNotBlank() } ?: "").replace("\"", "\\\"")

android {
    namespace = "com.veryinterestingcam.payload"
    compileSdk = 35

    defaultConfig {
        minSdk = 26

        buildConfigField("String", "PAYLOAD_VERSION_NAME", "\"$payloadVersionName\"")
        buildConfigField("long", "PAYLOAD_VERSION_CODE", "${payloadVersionCode}L")
        buildConfigField("String", "PAYLOAD_BRANCH", "\"$payloadBranch\"")
        buildConfigField("String", "PAYLOAD_COMMIT_SHA", "\"$payloadCommitSha\"")
        buildConfigField("String", "PAYLOAD_BUILD_TIME_UTC", "\"$payloadBuildTimeUtc\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":host-api"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}

val buildHotPayloadDex = tasks.register("buildHotPayloadDex") {
    group = "hotswap"
    description = "Compiles :payload release classes into a standalone single-DEX bundle for InMemoryDexClassLoader hot-swapping."
    dependsOn("bundleReleaseAar")

    val aarFile = layout.buildDirectory.file("outputs/aar/payload-release.aar")
    val outDir = layout.buildDirectory.dir("outputs/hot")
    val tmpDir = layout.buildDirectory.dir("tmp/hotPayload")
    val artifactTypeAttr = org.gradle.api.attributes.Attribute.of("artifactType", String::class.java)
    val compileClasspathJars = configurations.getByName("releaseCompileClasspath")
        .incoming
        .artifactView {
            attributes {
                attribute(artifactTypeAttr, "android-classes-jar")
            }
        }
        .files

    inputs.file(aarFile)
    inputs.files(compileClasspathJars)
    outputs.file(outDir.map { it.file("payload.dex") })

    doLast {
        val sdkDir = android.sdkDirectory
        val preferredD8 = File(sdkDir, "build-tools/${android.buildToolsVersion}/lib/d8.jar")
        val d8Jar = if (preferredD8.isFile) {
            preferredD8
        } else {
            File(sdkDir, "build-tools").listFiles()
                ?.filter { it.isDirectory }
                ?.sortedByDescending { it.name }
                ?.map { File(it, "lib/d8.jar") }
                ?.firstOrNull { it.isFile }
                ?: throw GradleException("Could not locate d8.jar under ${sdkDir.absolutePath}/build-tools")
        }

        val androidJar = File(sdkDir, "platforms/android-35/android.jar")
        if (!androidJar.isFile) {
            throw GradleException("Missing android.jar at ${androidJar.absolutePath}")
        }

        val work = tmpDir.get().asFile
        if (work.exists()) work.deleteRecursively()
        val cpDir = File(work, "cp").apply { mkdirs() }
        val dexOutDir = File(work, "dex").apply { mkdirs() }
        val payloadClassesJar = File(work, "payload-classes.jar")

        ZipFile(aarFile.get().asFile).use { zip ->
            val entry = zip.getEntry("classes.jar")
                ?: throw GradleException("classes.jar not found inside ${aarFile.get().asFile}")
            zip.getInputStream(entry).use { input ->
                payloadClassesJar.outputStream().use { output -> input.copyTo(output) }
            }
        }

        val cpJars = ArrayList<File>()
        var idx = 0
        compileClasspathJars.files.forEach { f ->
            if (!f.exists()) return@forEach
            when {
                f.extension.equals("jar", ignoreCase = true) -> cpJars.add(f)
                f.extension.equals("aar", ignoreCase = true) -> {
                    ZipFile(f).use { zip ->
                        val entries = zip.entries()
                        while (entries.hasMoreElements()) {
                            val entry = entries.nextElement()
                            if (entry.isDirectory) continue
                            val name = entry.name
                            if (name == "classes.jar" || (name.startsWith("libs/") && name.endsWith(".jar"))) {
                                val safeName = name.replace('/', '_')
                                val extracted = File(cpDir, "${idx++}_${f.nameWithoutExtension}_$safeName")
                                zip.getInputStream(entry).use { input ->
                                    extracted.outputStream().use { output -> input.copyTo(output) }
                                }
                                cpJars.add(extracted)
                            }
                        }
                    }
                }
            }
        }

        val args = mutableListOf(
            "--release",
            "--min-api", "26",
            "--output", dexOutDir.absolutePath,
            "--lib", androidJar.absolutePath
        )
        cpJars.forEach { jar ->
            args.add("--classpath")
            args.add(jar.absolutePath)
        }
        args.add(payloadClassesJar.absolutePath)

        project.javaexec {
            classpath(d8Jar)
            mainClass.set("com.android.tools.r8.D8")
            this.args = args
        }

        val classesDex = File(dexOutDir, "classes.dex")
        val classes2Dex = File(dexOutDir, "classes2.dex")
        if (!classesDex.isFile) {
            throw GradleException("d8 did not emit classes.dex in ${dexOutDir.absolutePath}")
        }
        if (classes2Dex.exists()) {
            throw GradleException("Payload exceeded single-DEX limit (classes2.dex generated). Split or enable multi-dex payload loading.")
        }

        val finalDir = outDir.get().asFile.apply { mkdirs() }
        val finalDex = File(finalDir, "payload.dex")
        classesDex.copyTo(finalDex, overwrite = true)
        logger.lifecycle("Built hot-swap payload: ${finalDex.absolutePath} (${finalDex.length()} bytes)")
    }
}
