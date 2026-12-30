package com.bipopush.updater

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.system.Os
import android.util.Log
import com.facebook.react.views.text.ReactFontManager
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persisted OTA state. MainApplication calls [recoverIfNeeded] and [bundleFilePath] at startup to pick the
 * JS bundle; the native module stages, activates and rolls back bundles.
 *
 * Crash guard: a freshly applied bundle is confirmed by `notifyAppReady()` once the app rendered. Only launches
 * that show a screen count against it: Android also starts the process without UI (push messages, WorkManager,
 * broadcast receivers), and those never render, so they must not roll a healthy bundle back.
 *
 * Each release lives in `files/BipoPush/bundles/<artifactId>/` (bundle + `drawable-*`/`raw` assets next to
 * it, which is where React Native looks for images of a bundle loaded from a file). React Native gets the
 * stable path `files/BipoPush/current/index.android.bundle`, where `current` is a symlink to the active
 * release, so switching releases is a symlink swap plus a reload.
 */
object BipoPushStore {
  private const val TAG = "BipoPush"
  const val BUNDLE_FILE = "index.android.bundle"

  private lateinit var context: Context

  /** Whether React Native was started from [bundleFilePath] (true) or from the embedded bundle (false). */
  @Volatile
  internal var startedFromFile = false
    private set

  data class Slot(val artifactId: String, val version: Int) {
    fun toJson(): String = JSONObject().put("artifactId", artifactId).put("version", version).toString()
  }

  fun init(ctx: Context) {
    if (!::context.isInitialized) context = ctx.applicationContext
  }

  private val prefs: SharedPreferences
    get() = context.getSharedPreferences("bipopush", Context.MODE_PRIVATE)

  private fun slot(name: String): Slot? =
    prefs.getString(name, null)?.let {
      try {
        val json = JSONObject(it)
        Slot(json.getString("artifactId"), json.optInt("version", 0))
      } catch (_: Exception) {
        null
      }
    }

  internal fun setSlot(name: String, slot: Slot?) {
    prefs.edit().apply { if (slot == null) remove(name) else putString(name, slot.toJson()) }.commit()
  }

  val active: Slot? get() = slot("active")
  val previous: Slot? get() = slot("previous")
  val staged: Slot? get() = slot("staged")

  private fun bool(key: String) = prefs.getBoolean(key, false)
  private fun setBool(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).commit()
  private fun string(key: String) = prefs.getString(key, null)
  private fun setString(key: String, value: String?) =
    prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.commit()

  var pendingVerification: Boolean
    get() = bool("pending")
    set(value) { setBool("pending", value) }

  private var pendingBoots: Int
    get() = prefs.getInt("pendingBoots", 0)
    set(value) { prefs.edit().putInt("pendingBoots", value).commit() }

  /** Release activated by the last apply, reported to the API once JS confirms it booted. */
  var justApplied: String?
    get() = string("justApplied")
    set(value) { setString("justApplied", value) }

  /** Release dropped by an automatic crash rollback, reported once on the next healthy boot. */
  var crashRolledBack: String?
    get() = string("crashRolledBack")
    set(value) { setString("crashRolledBack", value) }

  private const val ROLLED_BACK_KEPT = 20

  /**
   * Releases this device rolled back from (crash guard or the app's own rollback), newest last. Sent with every
   * check and refused by [BipoPushUpdaterModule.downloadUpdate], so a lost report can't bring one back.
   */
  val rolledBackArtifactIds: List<String>
    get() =
      try {
        val list = JSONArray(string("rolledBack") ?: "[]")
        (0 until list.length()).map { list.getString(it) }
      } catch (_: Exception) {
        emptyList()
      }

  fun rememberRolledBack(artifactId: String) {
    val list = (rolledBackArtifactIds - artifactId + artifactId).takeLast(ROLLED_BACK_KEPT)
    setString("rolledBack", JSONArray(list).toString())
  }

  /** Test hook: ignore notifyAppReady() until the crash guard rolls back, as if the bundle kept crashing. */
  var simulatingCrash: Boolean
    get() = bool("simulatingCrash")
    set(value) { setBool("simulatingCrash", value) }

  /** Activate the staged bundle on the next cold start (install mode "next launch"). */
  var applyOnNextLaunch: Boolean
    get() = bool("applyOnNextLaunch")
    set(value) { setBool("applyOnNextLaunch", value) }

  /**
   * Minimum time between automatic checks the server last asked for (seconds; 0 = not known yet), kept across
   * launches: an app over its plan's limits is asked to check rarely.
   */
  var checkIntervalSeconds: Long
    get() = prefs.getLong("checkInterval", 0)
    set(value) { prefs.edit().putLong("checkInterval", value).commit() }

  /** Last automatic check (ms since 1970), so the minimum interval survives restarts. */
  var lastCheckAt: Long
    get() = prefs.getLong("lastCheckAt", 0)
    set(value) { prefs.edit().putLong("lastCheckAt", value).commit() }

  /**
   * One id per device for this app, kept once created. New installs derive it from ANDROID_ID (per signing key,
   * user and device), which survives a reinstall, so a reinstall doesn't count as a second device. Only a hash
   * leaves the device, never the identifier itself.
   */
  val deviceId: String
    get() = string("deviceId") ?: (androidId()?.let(::hashedDeviceId) ?: UUID.randomUUID().toString().lowercase()).also { setString("deviceId", it) }

  @SuppressLint("HardwareIds")
  private fun androidId(): String? =
    Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
      // Blank on some emulators; the constant is a known duplicate from old devices.
      ?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }

  /** Same derivation as iOS: the first 32 hex digits of SHA-256("bipopush:" + native id). */
  fun hashedDeviceId(nativeId: String): String =
    MessageDigest.getInstance("SHA-256").digest("bipopush:${nativeId.lowercase()}".toByteArray()).take(16).joinToString("") { "%02x".format(it) }

  // ── Files ──────────────────────────────────────────────────────────────────────────────────────

  private fun root() = File(context.filesDir, "BipoPush")
  fun bundlesDir() = File(root(), "bundles").apply { mkdirs() }
  /** Content-addressed asset files (by SHA-256), shared by every downloaded version. */
  fun assetsDir() = File(root(), "assets").apply { mkdirs() }
  fun releaseDir(artifactId: String) = File(bundlesDir(), artifactId)
  fun bundleFile(slot: Slot): File? = File(releaseDir(slot.artifactId), BUNDLE_FILE).takeIf { it.isFile }
  private fun currentLink() = File(root(), "current")

  /** Points `current` at a release folder (atomic: a new symlink renamed over the old one). */
  internal fun pointCurrentAt(slot: Slot) {
    val tmp = File(root(), "current.tmp")
    tmp.delete()
    Os.symlink(releaseDir(slot.artifactId).absolutePath, tmp.absolutePath)
    Os.rename(tmp.absolutePath, currentLink().absolutePath)
  }

  // ── MainApplication entry points ───────────────────────────────────────────────────────────────

  /**
   * Path of the OTA bundle for React Native (`jsBundleFilePath`), or null to run the embedded bundle.
   * Call after [recoverIfNeeded]. React Native asks for it when it starts, which a launch without UI may never do.
   */
  @JvmStatic
  fun bundleFilePath(ctx: Context): String? {
    init(ctx)
    dropBundlesFromOtherBuild()
    watchScreens(ctx)
    chooseBundle()
    val slot = active
    if (slot == null || bundleFile(slot) == null) {
      if (slot != null) setSlot("active", null)
      startedFromFile = false
      return null
    }
    return try {
      pointCurrentAt(slot)
      startedFromFile = true
      File(currentLink(), BUNDLE_FILE).absolutePath
    } catch (e: Exception) {
      Log.w(TAG, "could not link the active bundle, using the embedded one", e)
      startedFromFile = false
      null
    }
  }

  /** The installed build: version name, version code and install time (it changes with every install or update). */
  private fun currentNativeBuild(): String? = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    "${info.versionName}|$code|${info.lastUpdateTime}"
  } catch (e: Exception) {
    null
  }

  /**
   * Downloaded bundles belong to the build that downloaded them. After a Play Store update (or any new APK)
   * they are dropped: they were made for the old native code, and the new build carries its own bundle.
   */
  private fun dropBundlesFromOtherBuild() {
    val build = currentNativeBuild() ?: return
    val known = string("nativeBuild")
    if (known == build) return
    if (active != null || staged != null || previous != null) {
      Log.i(TAG, "new app build — dropping the updates downloaded by the previous one")
      reset()
      lastCheckAt = 0
    }
    setString("nativeBuild", build)
  }

  /**
   * Call once per cold start, in `Application.onCreate`, before React Native boots: starts watching for the
   * app's screens. The bundle itself is chosen (and a bundle that never confirmed rolled back) when React
   * Native asks for it, in [bundleFilePath].
   */
  @JvmStatic
  fun recoverIfNeeded(ctx: Context) {
    init(ctx)
    dropBundlesFromOtherBuild()
    watchScreens(ctx)
  }

  /** This process showed a screen (an activity was created). */
  @Volatile
  private var screenShown = false

  /** This process already counted its launch in [pendingBoots]. */
  @Volatile
  private var launchCounted = false

  @Volatile
  private var watching = false

  @Volatile
  private var bundleChosen = false

  private fun watchScreens(ctx: Context) {
    if (watching) return
    val app = ctx.applicationContext as? Application ?: return
    watching = true
    app.registerActivityLifecycleCallbacks(
      object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
          if (screenShown) return
          screenShown = true
          countLaunch()
        }

        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
      },
    )
  }

  /** Counts this process once against a bundle waiting for `notifyAppReady()`, if it showed a screen. */
  @Synchronized
  private fun countLaunch() {
    if (!screenShown || launchCounted || !pendingVerification) return
    launchCounted = true
    pendingBoots += 1
  }

  /**
   * A bundle applied right away starts in this process, so this is its first launch: if it crashes, the next one
   * rolls back. Not counted in the background, where it may never draw. A process restart counts by itself.
   */
  @Synchronized
  fun countReload(onScreen: Boolean) {
    if (!onScreen || launchCounted || !pendingVerification) return
    launchCounted = true
    pendingBoots += 1
  }

  /** The reload didn't happen: the process restarts instead, and the new one counts its own launch. */
  @Synchronized
  fun uncountReload() {
    if (!launchCounted || !pendingVerification) return
    launchCounted = false
    pendingBoots = 0
  }

  /**
   * Once per process, when React Native asks for the bundle: a bundle still waiting for `notifyAppReady()` after
   * an earlier launch that showed a screen crashed or hung, so go back to the previous one; otherwise a bundle
   * downloaded for "next launch" starts now.
   */
  @Synchronized
  private fun chooseBundle() {
    if (bundleChosen) return
    bundleChosen = true
    if (pendingVerification) {
      // Launches before this one that showed a screen and never confirmed.
      val earlier = pendingBoots - (if (launchCounted) 1 else 0)
      val failed = active
      if (earlier >= 1 && failed != null) {
        Log.w(TAG, "bundle ${failed.artifactId} did not confirm notifyAppReady — rolling back")
        crashRolledBack = failed.artifactId
        rememberRolledBack(failed.artifactId)
        simulatingCrash = false
        restorePrevious()
      }
    } else if (applyOnNextLaunch) {
      // Install mode "next launch": the update downloaded earlier starts now, and this launch counts if it
      // shows a screen, so a crash right away is rolled back on the following launch.
      applyOnNextLaunch = false
      activateStaged()
      countLaunch()
    }
    registerFonts()
  }

  private val FONT_EXTENSIONS = setOf("ttf", "otf")

  /**
   * Registers the fonts the JS bundle requires (.ttf / .otf) under the names `fontFamily` uses: from the
   * active release, or from the APK when running the embedded bundle (Metro puts them in res/raw, which
   * React Native doesn't load as fonts by itself). No native font setup needed either way.
   */
  fun registerFonts() {
    val slot = active
    val files =
      if (slot != null) {
        releaseDir(slot.artifactId).walkTopDown().filter { it.isFile && it.extension.lowercase() in FONT_EXTENSIONS }.toList()
      } else {
        embeddedFonts()
      }
    for (file in files) {
      try {
        val typeface = Typeface.createFromFile(file)
        for (name in FontNames.read(file)) {
          ReactFontManager.getInstance().setTypeface(name, Typeface.NORMAL, typeface)
        }
      } catch (e: Exception) {
        Log.w(TAG, "could not register font ${file.name}", e)
      }
    }
  }

  /** Copies res/raw fonts out of the installed APK(s) once per app version (Typeface needs a file). */
  private fun embeddedFonts(): List<File> {
    val dir = File(root(), "embedded-fonts")
    return try {
      val info = context.applicationInfo
      val apks = listOfNotNull(info.sourceDir) + (info.splitSourceDirs?.toList() ?: emptyList())
      val stamp = apks.joinToString("|") { "${it}:${File(it).lastModified()}" }
      val marker = File(dir, ".source")
      if (!marker.isFile || marker.readText() != stamp) {
        dir.deleteRecursively()
        dir.mkdirs()
        for (apk in apks) {
          ZipFile(apk).use { zip ->
            for (entry in zip.entries()) {
              val name = entry.name
              // res/raw/… in debug builds; release builds shorten resource paths (e.g. res/cO.ttf).
              if (!name.startsWith("res/") || name.substringAfterLast('.').lowercase() !in FONT_EXTENSIONS) continue
              zip.getInputStream(entry).use { input -> File(dir, name.substringAfterLast('/')).outputStream().use { input.copyTo(it) } }
            }
          }
        }
        marker.writeText(stamp)
      }
      dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in FONT_EXTENSIONS } ?: emptyList()
    } catch (e: Exception) {
      Log.w(TAG, "could not read embedded fonts", e)
      emptyList()
    }
  }

  // ── Transitions ────────────────────────────────────────────────────────────────────────────────

  fun activateStaged(): Slot? {
    val next = staged ?: return null
    if (bundleFile(next) == null) return null
    setSlot("previous", active)
    setSlot("active", next)
    setSlot("staged", null)
    pendingVerification = true
    pendingBoots = 0
    launchCounted = false
    justApplied = next.artifactId
    return next
  }

  /** Back to the previous OTA bundle if it still exists, otherwise to the embedded bundle. */
  fun restorePrevious() {
    val prev = previous?.takeIf { bundleFile(it) != null }
    setSlot("active", prev)
    setSlot("previous", null)
    pendingVerification = false
    pendingBoots = 0
    launchCounted = false
    justApplied = null
  }

  fun reset() {
    for (name in listOf("active", "previous", "staged")) setSlot(name, null)
    applyOnNextLaunch = false
    pendingVerification = false
    pendingBoots = 0
    launchCounted = false
    justApplied = null
    removeUnusedFiles()
  }

  fun confirmBoot() {
    pendingVerification = false
    pendingBoots = 0
    launchCounted = false
    removeUnusedFiles()
  }

  /** Deletes release folders that are not active, previous or staged, and assets none of them use. */
  fun removeUnusedFiles() {
    val slots = listOfNotNull(active, previous, staged)
    val keep = slots.map { it.artifactId }.toSet()
    bundlesDir().listFiles()?.forEach { if (it.name !in keep) it.deleteRecursively() }
    val used = mutableSetOf<String>()
    for (slot in slots) {
      val manifest = File(releaseDir(slot.artifactId), "manifest.json")
      if (!manifest.isFile) continue
      try {
        val list = JSONArray(manifest.readText())
        for (i in 0 until list.length()) used.add(list.getJSONObject(i).getString("sha256"))
      } catch (_: Exception) {
        // A broken manifest only means its assets may be downloaded again.
      }
    }
    assetsDir().listFiles()?.forEach { if (it.name !in used) it.delete() }
  }
}
