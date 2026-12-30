import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject
import org.gradle.process.ExecOperations

// Packaged locale qualifiers are read from tools/i18n/locales.json entries where packaged = true.
// That catalogue is owned by the engine (engine/tools/i18n), which holds the strings; the copy
// here exists only because Gradle needs the list before any dependency is resolved. Change it there
// first, then copy it across, or the app will package a locale set core does not translate.
// The build consumes the ``resourceQualifier`` field specifically (NOT languageTag, NOT weblateCode): a
// runtime BCP-47 tag fed straight into localeFilters is the bug this schema exists to prevent.
// Parsing uses groovy.json.JsonSlurper, available on every Gradle build script classpath.
val localesCatalogueFile = rootProject.file("tools/i18n/locales.json")
@Suppress("UNCHECKED_CAST")
val packagedLocaleQualifiers: Set<String> = run {
    if (!localesCatalogueFile.isFile) return@run emptySet()
    val raw = groovy.json.JsonSlurper().parseText(localesCatalogueFile.readText()) as List<Map<String, Any>>
    raw.mapNotNull { entry ->
        if ((entry["packaged"] as? Boolean) == true) entry["resourceQualifier"] as? String else null
    }.toSet()
}

// The languages whose strings stay resources. Android keeps resource tables uncompressed in the APK (and installs no
// other kind from Android 11 on), so 24 of them weighed 5.8 MB; the rest are packed by PackLanguages into compressed
// files the app reads itself (LanguageFiles in core, which has the same list as INSIDE).
val languagesInside = setOf("en", "en-rGB", "ru")

plugins {
    alias(libs.plugins.android.application)
    // Kotlin is provided by AGP 9's built-in Kotlin support. KSP 2.3.6+ is compatible with it.
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    // Consumes :baselineprofile's output and packages it as baseline.prof.
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.licensee)
}

android {
    namespace = "tv.own.owntv"
    compileSdk {
        version = release(37)
    }

    // Signing credentials AND local-only build switches, kept in a standalone properties file OUTSIDE
    // the repo. Gradle only reads gradle.properties from GRADLE_USER_HOME or the project dir, so this
    // one is loaded by hand. Declared here because defaultConfig below already needs it.
    val localSigningProps = Properties().apply {
        val f = File(System.getProperty("user.home"), ".skmate/signing.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

    defaultConfig {
        // SkMate IPTV's own id: installs beside other builds, never over them. The Kotlin namespace stays the
        // upstream one so the fork keeps merging cleanly.
        applicationId = "uz.skmate.iptv"
        minSdk = 24
        targetSdk = 36
        // CI injects these from the git tag (see .github/workflows/android.yml) so releases never
        // need a manual edit here. The fallbacks are only used for local/debug builds — pinned HIGH
        // (99999, mirroring versionName 99.99.99) so a local/debug APK is always "newer" than any
        // published release and installs straight over it (no INSTALL_FAILED_VERSION_DOWNGRADE).
        versionCode = (System.getenv("VERSION_CODE") ?: "99999").toInt()
        // CI injects VERSION_NAME from the git tag for releases. The fallback is only ever used by
        // LOCAL builds (i.e. debug), so we pin it to 99.99.99 — that way a dev build is always "newer"
        // than any published release and the in-app updater never offers an "update" while developing.
        versionName = System.getenv("VERSION_NAME") ?: "99.99.99"

        // Opt-in local diagnostic APKs keep the rolling playback trace enabled even when they are
        // release-signed (so they can update an installed production build without changing its data).
        buildConfigField(
            "boolean",
            "DIAGNOSTIC_BUILD",
            (providers.gradleProperty("diagnosticBuild").orNull == "true").toString(),
        )

        // Maintainer-only tools (today: the "Rebuild Now Trending" button in Home settings, which
        // bypasses the multi-day Trending fetch timer so a reported problem can be reproduced on the
        // spot). Off unless `owntv.devTools=true` is set as a Gradle property or in the out-of-repo
        // properties file, so CI and every published APK compile it out — R8 drops the dead branch.
        buildConfigField(
            "boolean",
            "DEV_TOOLS",
            (
                (
                    providers.gradleProperty("owntv.devTools").orNull
                        ?: localSigningProps.getProperty("owntv.devTools")
                    ) == "true"
                ).toString(),
        )

        // Shared secret the default metadata Worker's edge rule requires (`x-owntv-key`). NEVER in the
        // repo: env var (how CI injects the GitHub secret) > Gradle property > the out-of-repo properties
        // file, exactly like the signing values below. Fork CI and fresh clones resolve "" and keep
        // working — a blank key makes the app fall back to the unprotected workers.dev base URL.
        val edgeKey = System.getenv("OWNTV_EDGE_KEY")
            ?: providers.gradleProperty("owntv.edgeKey").orNull
            ?: localSigningProps.getProperty("owntv.edgeKey")
            ?: ""
        buildConfigField("String", "TMDB_EDGE_KEY", "\"${edgeKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")

        // SkMate's own TMDB key: posters and descriptions straight from TMDB when the viewer has set no key of
        // their own. Never in the repo: env var (CI's GitHub secret) > Gradle property > the out-of-repo file.
        val tmdbKey = System.getenv("SKMATE_TMDB_KEY")
            ?: providers.gradleProperty("skmate.tmdbKey").orNull
            ?: localSigningProps.getProperty("skmate.tmdbKey")
            ?: ""
        buildConfigField("String", "TMDB_KEY", "\"${tmdbKey.filter { it.isLetterOrDigit() }}\"")

        // The Lite page renewed from the site (features/drm/DrmSite.kt): where it is, and the public half of the key
        // it is signed with (base64, from web/packages/drm/sign-android.mjs). Without a key nothing is ever asked for.
        // The environment is for test builds, which have a site and a key of their own.
        val liteSite = System.getenv("LITE_SITE") ?: "https://skmate.uz/lite/android/"
        val liteKey = System.getenv("LITE_KEY")
            ?: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEenUAiqJLkGcPhKTTiE/dSOIb2FVhx8kUVXb3ecLnCNAD7ourVJ9YVB5Il47Dn3mcyaTeVfiNTT0N5ezWGxTocw=="
        buildConfigField("String", "LITE_SITE", "\"$liteSite\"")
        buildConfigField("String", "LITE_KEY", "\"${liteKey.filter { it.isLetterOrDigit() || it in "+/=" }}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // One APK per processor family, so a TV downloads and keeps only the player libraries it runs:
    //   standard  armeabi-v7a  installs on every arm TV box (64-bit chips run it too), the default
    //                          download and the 32-bit Nvidia Shield TV 2015/2017
    //   arm64     arm64-v8a    the in-app update on a TV already running the 64-bit build
    //   x86_64    x86_64       emulators only
    // Shipping both arm ABIs in one file made it ~78 MB, and the unpacked libraries doubled that on
    // the TV's storage. x86 (32-bit Intel) is dropped entirely: even emulators use x86_64.
    //
    // Local dev: pick a flavor in Android Studio's "Build Variants" panel before Run (standard for
    // real devices / arm emulators, x86_64 for an x86_64 emulator).
    flavorDimensions += "abi"
    productFlavors {
        create("standard") {
            dimension = "abi"
            ndk { abiFilters += listOf("armeabi-v7a") }
        }
        create("arm64") {
            dimension = "abi"
            ndk { abiFilters += listOf("arm64-v8a") }
        }
        create("x86_64") {
            dimension = "abi"
            ndk { abiFilters += listOf("x86_64") }
        }
    }

    // Release signing: env vars first (that is how CI injects the GitHub secrets), then Gradle
    // properties as a local fallback. Put the local ones in the USER-WIDE file — never in the repo:
    //
    //   C:\Users\<you>\.gradle\gradle.properties
    //     owntv.keystoreFile=E:\\MEGA\\CODE\\Github_Keystore\\owntv.keystore
    //     owntv.keystorePassword=...
    //     owntv.keyAlias=...
    //     owntv.keyPassword=...
    //
    // With those set, `./gradlew :app:assembleStandardRelease` produces a release-signed APK in any
    // terminal with no env-var dance, so a local dev build installs straight over a published
    // release (`adb install -r`) and upgrade/migration testing works with real data.
    // When neither source is configured — fork CI, or a fresh clone — nothing here applies and
    // builds still succeed, just unsigned.
    // Third source: the standalone out-of-repo properties file, loaded above defaultConfig.
    fun signingValue(env: String, property: String): String? =
        System.getenv(env)
            ?: providers.gradleProperty(property).orNull
            ?: localSigningProps.getProperty(property)

    val releaseKeystore = signingValue("KEYSTORE_FILE", "owntv.keystoreFile")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = signingValue("KEYSTORE_PASSWORD", "owntv.keystorePassword")
                keyAlias = signingValue("KEY_ALIAS", "owntv.keyAlias")
                keyPassword = signingValue("KEY_PASSWORD", "owntv.keyPassword")
            }
        }
    }

    testOptions {
        // JVM unit tests hit android.util.Log / SystemClock in the code under test (StalkerAuthManager
        // etc.); return defaults (no-op log, 0 clock) instead of "not mocked" crashes.
        unitTests.isReturnDefaultValues = true
        // The screens that are pressed in a test (Robolectric) draw with the app's own strings and fonts.
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        debug {
            // Pseudolocales (en-XA / ar-XB) are generated for the debug BuildType, NOT androidResources.
            // They are the pseudolocale QA instrument; localeFilters below would otherwise strip them,
            // so the debug-only qualifiers are added back via the per-variant API in the androidComponents
            // block at the bottom of this file (see docs/internationalization.md 0b, "Pseudolocales must
            // survive the filter").
            isPseudoLocalesEnabled = true
            // tools/dev/tv.sh --fast: a debug build signed with the project key installs over the
            // release on a test TV, so its data (playlists, EPG) stays. Off unless the script asks.
            if (releaseKeystore != null && System.getenv("SKMATE_DEV_SIGN") == "1") {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            // Stable AGP release optimization API. Keep both code and resource shrinking enabled;
            // the optimized default rules are extended by the project-specific keep rules.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Packages only the catalogue entries marked packaged = true. Strips library locale folders
        // that the app does not officially support: appcompat 1.7.1 alone contributes ~85 locale folders
        // to the APK today, and without this filter they all ship. Standalone filters cannot strip
        // locales once packaged (shrinkResources removes unreferenced resources, never locales). The
        // debug-only pseudolocale qualifiers (`en-rXA`, `ar-rXB`) are added back for debug variants via
        // the androidComponents variant API below; release deliberately ships neither.
        // Equivalent to `localeFilters += ...` but avoids confusion with the SetProperty variant form.
        localeFilters.addAll(packagedLocaleQualifiers intersect languagesInside)
    }

    lint {
        // CI gates on this (see .github/workflows/android.yml), so an error must mean something.
        abortOnError = true
        warningsAsErrors = false
        // A counted sentence must use Android plural resources; keep this invariant fatal so a new
        // extraction cannot reintroduce English-only quantity wording.
        fatal += "PluralsCandidate"
        checkDependencies = false
        // Media3's player API surface is almost entirely @UnstableApi; this app is built on it, so
        // the check fires ~90 times across the player, Home and Live code and carries no signal.
        // Opting in file-by-file would only move the same acknowledgement into ~12 annotations.
        disable += "UnsafeOptInUsageError"
        // local.properties is developer-local and never committed (its Windows SDK path can't be
        // escaped without breaking the local tooling that writes it). CI has no such file at all.
        disable += "PropertyEscape"
        // en-rGB is an intentional partial regional override of the canonical en-US source; its
        // omitted keys fall back to values/ and must not make every default string a lint error.
        disable += "MissingTranslation"
        // Reports are what a failed CI run is inspected from. Since AGP 9.3 the HTML/XML/text
        // reports are always generated, so there is nothing left to switch on here.
    }

    packaging {
        jniLibs {
            // Debug symbols are stripped at packaging (the NDK C++ runtime alone ships ~8 MB of them).
            // The player libraries are already stripped at the source and come out byte-identical.
            // libVLC and libmpv both ship the NDK C++ runtime.
            pickFirsts += "**/libc++_shared.so"
            // On armeabi-v7a the merge kept libVLC's old libc++_shared (no std::from_chars<float>), and
            // libmpv.so needs that symbol: on a 32-bit TV (Haier, Fire TV) the first channel opened
            // crashed with UnsatisfiedLinkError. src/main/jniLibs/armeabi-v7a/libc++_shared.so is
            // libmpv's own runtime (newer, a superset), and the app's own libs win the merge.
            // Compressed inside the APK: the download is about half the size (the player libraries are most
            // of it). Android unpacks them once at install.
            useLegacyPackaging = true
            // libVLC is a third of the file: the app fetches it by itself after the first screen (VlcEngine), from the
            // archives tools/engine/pack.py makes of src/main/jniLibs. -Powntv.bundleVlc=true keeps it inside.
            if (providers.gradleProperty("owntv.bundleVlc").orNull != "true") {
                excludes += listOf("**/libvlc.so", "**/libvlcjni.so")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time on Android 7: the platform has it only from Android 8.
        isCoreLibraryDesugaringEnabled = true
    }
}

// Re-add the debug-only pseudolocale qualifiers that the shared `localeFilters` set above would
// otherwise strip. This is the per-variant SetProperty form of localeFilters (the androidResources
// block sets the MutableSet extension form, which applies to all variants equally and so cannot keep
// pseudolocales out of release). Release variants ship neither pseudolocale. Verified syntax against
// the AGP 9.2.1 variant API (ApplicationAndroidComponentsExtension.onVariants +
// ApplicationAndroidResources.localeFilters: SetProperty<String>); re-verify before deviating.
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.androidResources.localeFilters.addAll("en-rXA", "ar-rXB")
    }
}

// --- languages as compressed files ---------------------------------------------------------
//
// Every packaged language but languagesInside, out of the same strings*.xml: the app's, core's and the libraries'.
@CacheableTask
abstract class PackLanguages : DefaultTask() {
    /** The libraries' resource folders. The app's own and core's come after them: a later one wins, as in the merge. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val libraryResources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val appResources: ConfigurableFileCollection

    /** The app's and core's code: a string nobody names there is left out, as the shrinker leaves out a resource. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val code: ConfigurableFileCollection

    @get:Input
    abstract val languages: SetProperty<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val folders = (libraryResources.files.reversed() + appResources.files).filter { it.isDirectory }
        val source = texts(folders, "values")
        // What a region does not say its language does, as es-rUS falls back to es.
        val packed = languages.get().associateWith { q ->
            (if ("-r" in q && !q.startsWith("zh")) texts(folders, "values-" + q.substringBefore("-r")) else emptyMap()) +
                texts(folders, "values-$q")
        }
        val ours = texts(appResources.files, "values").keys
        val word = Regex("[A-Za-z_][A-Za-z_0-9]*")
        val named = code.files.flatMapTo(HashSet()) { file -> word.findAll(file.readText()).map { it.value } }
        val names = packed.values.flatMap { it.keys }.toSortedSet().filter { it !in ours || it.substringBefore('#') in named }
        val dir = output.get().asFile.resolve("lang").apply { deleteRecursively(); mkdirs() }
        dir.resolve("names").writeText(names.joinToString("\n"))
        packed.forEach { (q, texts) ->
            // A plural's missing form is not the source's: the language has no such form, and Android then takes "other".
            fun same(name: String) = texts[name] == null || ('#' !in name && texts[name] == source[name])
            dir.resolve(q).writeText(names.joinToString("\u0000") { if (same(it)) "\u0001" else texts.getValue(it) })
        }
    }

    private fun texts(folders: Collection<File>, name: String): Map<String, String> = buildMap {
        folders.flatMap { it.resolve(name).listFiles().orEmpty().sorted() }.filter { it.extension == "xml" }.forEach { file ->
            val root = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            root.elements().forEach { e ->
                val key = e.getAttribute("name")
                when (e.tagName) {
                    "string" -> put(key, plain(e.textContent))
                    "plurals" -> {
                        keys.removeAll { it.startsWith("$key#") }
                        e.elements().forEach { put("$key#${it.getAttribute("quantity")}", plain(it.textContent)) }
                    }
                }
            }
        }
    }

    private fun org.w3c.dom.Element.elements() =
        (0 until childNodes.length).map(childNodes::item).filterIsInstance<org.w3c.dom.Element>()

    /** A string as aapt2 writes it: runs of white space are one space outside quotes, quotes go, escapes are read. */
    private fun plain(raw: String): String = buildString {
        var quoted = false
        var space = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i++]
            if (!quoted && c.isWhitespace() && c != '\u00a0') { space = true; continue }
            if (space && isNotEmpty()) append(' ')
            space = false
            when {
                c == '"' -> quoted = !quoted
                c != '\\' || i == raw.length -> append(c)
                else -> when (val e = raw[i++]) {
                    'n' -> append('\n')
                    't' -> append('\t')
                    'u' -> { append(raw.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> append(e)
                }
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar(Char::uppercase)
        val libraries = variant.runtimeConfiguration.incoming.artifactView {
            attributes { attribute(Attribute.of("artifactType", String::class.java), "android-res") }
        }.files
        val pack = tasks.register<PackLanguages>("pack${name}Languages") {
            description = "Packs the translations that are not resources into assets/lang."
            libraryResources.from(libraries)
            appResources.from(
                rootProject.file("engine/player-core/src/main/res"),
                rootProject.file("engine/core/src/main/res"),
                layout.projectDirectory.dir("src/main/res"),
            )
            code.from(listOf("app", "engine/core", "engine/player-core").map { module ->
                fileTree(rootProject.file("$module/src/main")) { include("**/*.kt", "AndroidManifest.xml") }
            })
            languages.set(packagedLocaleQualifiers - languagesInside)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(pack, PackLanguages::output)
    }
}

// The profile is a list of code paths, not machine code, so one recording serves every ABI flavor.
// mergeIntoMain writes it to `src/main/generated/baselineProfiles/` instead of the recording flavor's
// own source set — required here because it has to be recorded on an x86_64 emulator (baseline
// profile collection needs API 33+, and the arm TV boxes this app targets are older) yet shipped in
// the `standard` arm APK.
baselineProfile {
    mergeIntoMain = true
}

// --- hardcoded-literal gate ----------------------------------------------------------------
//
// The same check CI runs, moved onto the developer's own machine. CI is still the enforcing gate —
// this only makes the failure arrive seconds after writing the string instead of minutes after
// pushing it, which matters most for work done here on main, where a hardcoded string used to reach
// a release build with nothing objecting.
//
// Deliberately NOT offered: any flag that records the literal and turns the build green. A red build
// means the string moves to strings_*.xml or is declared technical — those are the only two exits.
abstract class VerifyI18nLiterals : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val kotlinSources: ConfigurableFileCollection

    /** The checker and its two reviewed manifests: edit any of them and the verdict may change. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val toolInputs: ConfigurableFileCollection

    @get:Internal
    abstract val repoRoot: DirectoryProperty

    @get:OutputFile
    abstract val stamp: RegularFileProperty

    @get:Inject
    abstract val execOps: ExecOperations

    private fun interpreter(): String? = listOf("python", "python3").firstOrNull { candidate ->
        runCatching {
            execOps.exec {
                commandLine(candidate, "--version")
                isIgnoreExitValue = true
                standardOutput = ByteArrayOutputStream()
                errorOutput = ByteArrayOutputStream()
            }.exitValue == 0
        }.getOrDefault(false)
    }

    @TaskAction
    fun verify() {
        val python = interpreter()
        if (python == null) {
            // Failing here would block anyone without Python from building at all. Warn loudly
            // instead — CI still enforces it, so the worst case is a late failure, not a missed one.
            logger.warn(
                "\n  WARNING: Python was not found, so the hardcoded-text check did not run." +
                    "\n  Install Python 3 to catch untranslatable text before pushing; CI will still catch it.\n",
            )
            stamp.get().asFile.writeText("skipped: no python interpreter\n")
            return
        }
        val output = ByteArrayOutputStream()
        val result = execOps.exec {
            workingDir = repoRoot.get().asFile
            commandLine(python, "tools/i18n/check_hardcoded_strings.py", "verify", "--bootstrap")
            environment("PYTHONIOENCODING", "utf-8")
            isIgnoreExitValue = true
            standardOutput = output
            errorOutput = output
        }
        if (result.exitValue != 0) {
            logger.error(output.toString(Charsets.UTF_8))
            throw GradleException("Hardcoded text check failed — see the report above.")
        }
        stamp.get().asFile.writeText("ok\n")
    }
}

val verifyI18nLiterals = tasks.register<VerifyI18nLiterals>("verifyI18nLiterals") {
    group = "verification"
    description = "Fails the build on user-visible text left hardcoded in Kotlin."
    // Only :app lives in this repo now. Core's own Kotlin is gated by the identical task in the
    // core repo, so a literal cannot escape by moving between the two.
    kotlinSources.from(fileTree("src/main/java") { include("**/*.kt") })
    toolInputs.from(
        rootProject.file("tools/i18n/check_hardcoded_strings.py"),
        rootProject.file("tools/i18n/hardcoded_baseline.txt"),
        rootProject.file("tools/i18n/safe_literals.txt"),
    )
    repoRoot.set(rootProject.layout.projectDirectory)
    stamp.set(layout.buildDirectory.file("i18n/literal-inventory.txt"))
}

// preBuild fronts every variant, so debug compile checks and release assembles are both covered.
// Inputs are declared above, so an unchanged source tree makes this UP-TO-DATE and free.
tasks.named("preBuild") { dependsOn(verifyI18nLiterals) }

// Robolectric would fetch its Android from inside the test, past Gradle's cache and retries. Gradle gets it before the
// tests start, and they are told to stay offline.
val robolectricAndroid = configurations.create("robolectricAndroid") {
    isCanBeConsumed = false
    isTransitive = false
}
val robolectricFolder = tasks.register<Sync>("robolectricFolder") {
    from(robolectricAndroid)
    into(layout.buildDirectory.dir("robolectric"))
}
tasks.withType<Test>().configureEach {
    dependsOn(robolectricFolder)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric").get().asFile.path)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.lottie.compose)
    // The shared data/settings/sync module, built from source in /engine.
    implementation(libs.owntv.core)

    // The shared playback engine. The TV HUD in app/player/** drives it; it renders nothing itself,
    // so the mobile shell drives the same engine. Always on the same version as core.
    implementation(libs.owntv.player.core)

    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Compose (BOM-managed)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)

    // Compose for TV
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.tvprovider)

    // Lifecycle / Navigation
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // Not imported, but it holds androidx.navigationevent (what BackHandler runs on) and savedstate at the
    // versions the app is tested with; without it both fell back to older releases.
    implementation(libs.androidx.navigation.compose)

    // Preferences
    implementation(libs.androidx.datastore.preferences)

    // WorkManager (durable background sync)
    implementation(libs.androidx.work.runtime)

    // Baseline profiles: installs the merged library profiles (Compose, Media3, Room, ...) into
    // ART on first launch. SkMate IPTV is sideloaded, so without this the bundled profiles never apply.
    implementation(libs.androidx.profileinstaller)

    // Compat splash screen — branded cold start instead of a blank window.
    implementation(libs.androidx.core.splashscreen)

    // Serves the DRM design's page to its WebView straight out of the assets.
    implementation(libs.androidx.webkit)

    // The recorded startup journey. Regenerate with
    // `./gradlew :app:generateBaselineProfile` whenever the startup path changes. `mergeIntoMain`
    // collapses the per-variant tasks into that single one; it records against :app's x86_64 flavor
    // (see baselineprofile/build.gradle.kts) because collection needs an API 33+ device.
    baselineProfile(project(":baselineprofile"))

    // Database (Room, via KSP) + Paging
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Networking
    implementation(libs.okhttp)
    implementation(libs.zxing.core) // QR generation for the Remote (companion) add-source flow
    implementation(libs.juniversalchardet) // local subtitle charset detection

    // Media playback — libmpv (FFmpeg) is NOT declared here. `:player-core` exposes it as `api`, so it
    // arrives with core, on core's version. Two hosts each naming their own copy is exactly the
    // duplicate-class / duplicate-.so conflict a libmpv swap can run into.
    // Media3 / ExoPlayer — used ONLY for the VOD + image-subtitle (PGS/VOBSUB/DVB) handoff, where it
    // keeps video zero-copy AND renders bitmap subs on its own layer (mpv's direct path can't). Not a
    // sidecar: mpv is stopped first, so the provider only ever sees one connection.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls) // HLS (.m3u8) support for the Live preview engine
    // DASH (.mpd) — the container protected channels use. DefaultMediaSourceFactory only
    // builds a DASH source when this is on the classpath; without it a .mpd fails as "unsupported".
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.datasource.okhttp)

    // In-app YouTube trailer playback — WebView-backed IFrame player; the only ToS-clean
    // way to play YouTube trailers inside the app. Falls back to an "Open in YouTube" intent.
    implementation(libs.youtube.player)

    // Image loading
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)

    // Dependency injection
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)


    // Debug tooling
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Test
    testImplementation(libs.junit)
    // Test-only, never packaged: android.jar's org.json is a stub, and isReturnDefaultValues turns
    // every JSONObject call into a silent null/0. Backup/restore is all JSON, so the unit tests need
    // the real implementation to mean anything.
    testImplementation(libs.org.json)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    "robolectricAndroid"(libs.robolectric.android)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// Licence gate (spec, section 14): the build fails on any dependency whose licence is not on this
// list, which holds only licences GPL-3.0-or-later can absorb. Non-commercial and source-available
// licences are deliberately absent. The report feeds THIRD_PARTY_LICENSES.md
// (tools/licenses/gen_third_party.py).
licensee {
    allow("Apache-2.0")
    allow("MIT")
    allow("BSD-2-Clause")
    allow("BSD-3-Clause")
    allow("ISC")
    allow("Zlib")
    allow("LGPL-2.1-or-later")
    allow("LGPL-3.0-or-later")
    allow("GPL-3.0-only")
    allow("GPL-3.0-or-later")
    allowUrl("https://developer.android.com/studio/terms.html") {
        because("Android SDK components, redistributable as part of an Android app")
    }
    // Our own core (GPL-3.0-or-later) and the libmpv build (GPL-3.0-or-later
    // binaries, MIT wrapper) are published without an SPDX id in their POMs.
    allowDependency("uz.skmate.iptv", "core", libs.versions.owntvCore.get()) { because("GPL-3.0, our own core: engine/") }
    allowDependency("uz.skmate.iptv", "player-core", libs.versions.owntvCore.get()) { because("GPL-3.0, our own core: engine/") }
    allowUrl("https://github.com/PierfrancescoSoffritti/android-youtube-player/blob/master/LICENSE") {
        because("MIT (checked on GitHub 2026-10-28)")
    }
    // Tri-licensed MPL-1.1 / GPL / LGPL; we take it under the GPL.
    allowDependency("com.github.albfernandez", "juniversalchardet", "2.5.0") { because("MPL-1.1 OR GPL OR LGPL, used under the GPL") }
    // VLC's player library: LGPL-2.1-or-later (the POM only gives the licence page URL), compatible with our GPL-3.0.
    allowDependency("org.videolan.android", "libvlc-all", "3.7.7") { because("LGPL-2.1-or-later, used as a dynamically linked library") }
    allowDependency("uz.skmate.iptv", "libmpv", "2026.10.4") { because("GPL-3.0-or-later binaries, MIT wrapper: libmpv/") }
}

composeCompiler {
    // Engine models are immutable: see the file for why this matters on a weak TV.
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose-stability.conf"))
}
