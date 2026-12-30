# SkMate IPTV release keep rules (R8). Each rule guards a runtime lookup that R8 can't see
# statically — trim only with a full on-device regression (sync, both engines, backup).

# --- Crash reports: keep readable stack traces (mapping.txt still needed for names) ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- libmpv JNI: native code resolves MPVLib and its event callbacks by name ---
-keep class dev.jdtech.mpv.** { *; }

# --- libVLC JNI: JNI_OnLoad looks up org.videolan classes, fields and methods by name and fails the
#     whole library (and the app with it) when R8 removed or renamed even one of them ---
-keep class org.videolan.** { *; }

# --- WorkManager: workers are re-instantiated by FQCN string (KoinWorkerFactory matches
#     workerClassName against ::class.java.name, and WorkManager persists the name in its DB
#     across app updates) ---
-keep class * extends androidx.work.ListenableWorker

# --- Room: Room.getGeneratedImplementation() derives this exact class name and loads it
#     reflectively. Keep the generated database entry point in optimized release builds. ---
-keep class tv.own.owntv.core.database.OwnTVDatabase_Impl { *; }

# --- Persisted enum names: DataStore prefs, backup JSON ("t" = MediaType.name), and
#     per-setting modes (ZoomMode, ThemeMode, StartupMode, AnimationLevel, ResumeMode,
#     EpgAutoRefresh, PlaylistAutoRefresh, ...) round-trip through Enum.name/valueOf.
#     Renaming a constant would silently reset settings and break old backups. ---
-keep enum tv.own.owntv.** { *; }

# The player's screen is one huge composable (about fifty parameters). R8 once compiled it into code the device's
# verifier rejects (VerifyError, the app closed the moment a channel opened on full screen). Kept, it is not optimised.
-keep class tv.own.owntv.player.PlayerHudKt { *; }

# The MCP "Full access" tools list every settings key by reflection and read each key's declared type from its generic
# signature; R8 must keep both or a release build cannot tell an int setting from a text one.
-keepattributes Signature
-keepclassmembers class tv.own.owntv.core.settings.SettingsRepository$Keys { *; }

# The page of a site's player calls these by name (SiteView).
-keepclassmembers class tv.own.owntv.ui.components.SiteView$Ear {
    @android.webkit.JavascriptInterface <methods>;
}
