package com.bipopush.updater

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.util.Log
import com.facebook.react.ReactApplication
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.UiThreadUtil
import com.facebook.react.common.LifecycleState
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** Absolute ceilings, whatever an update declares: the API takes uploads up to 50 MiB. */
private const val MAX_BUNDLE_BYTES = 128L * 1024 * 1024
private const val MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024
private const val PATCH_OVERHEAD_BYTES = 1L * 1024 * 1024

/** Same JS interface as the iOS module (BipoPushUpdater.swift). */
class BipoPushUpdaterModule(private val reactContext: ReactApplicationContext) : ReactContextBaseJavaModule(reactContext) {
  private val executor = Executors.newSingleThreadExecutor()

  init {
    BipoPushStore.init(reactContext)
  }

  override fun getName() = "BipoPushUpdater"

  private class UpdateError(val code: String, message: String) : Exception(message)

  private data class Asset(val path: String, val sha256: String, val size: Long)

  // ── Config (AndroidManifest <meta-data>, written by `bipopush init` or the Expo plugin) ──────────

  private fun meta(key: String): String? {
    val info =
      if (Build.VERSION.SDK_INT >= 33) {
        reactContext.packageManager.getApplicationInfo(reactContext.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
      } else {
        @Suppress("DEPRECATION")
        reactContext.packageManager.getApplicationInfo(reactContext.packageName, PackageManager.GET_META_DATA)
      }
    return info.metaData?.getString(key)?.takeIf { it.isNotBlank() }
  }

  // ── Info ───────────────────────────────────────────────────────────────────────────────────────

  @ReactMethod
  fun getInfo(promise: Promise) {
    try {
      val pkg =
        if (Build.VERSION.SDK_INT >= 33) {
          reactContext.packageManager.getPackageInfo(reactContext.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
          @Suppress("DEPRECATION")
          reactContext.packageManager.getPackageInfo(reactContext.packageName, 0)
        }
      val buildNumber = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()
      val active = BipoPushStore.active
      val staged = BipoPushStore.staged
      promise.resolve(
        Arguments.createMap().apply {
          putString("platform", "android")
          putString("appVersion", pkg.versionName ?: "1.0.0")
          putString("buildNumber", buildNumber.toString())
          putString("bundleId", reactContext.packageName)
          putString("deviceId", BipoPushStore.deviceId)
          putString("osVersion", Build.VERSION.RELEASE)
          putString("brand", Build.MANUFACTURER)
          putString("model", Build.MODEL)
          putString("appKey", meta("BipoPushAppKey"))
          putString("apiUrl", meta("BipoPushApiUrl"))
          putBoolean("hasPublicKey", signingKeyText() != null)
          putString("signingKey", signingKeyText())
          putString("currentArtifactId", active?.artifactId)
          if (active != null) putInt("currentVersion", active.version) else putNull("currentVersion")
          putString("stagedArtifactId", staged?.artifactId)
          if (staged != null) putInt("stagedVersion", staged.version) else putNull("stagedVersion")
          putString("previousArtifactId", BipoPushStore.previous?.artifactId)
          putBoolean("pendingVerification", BipoPushStore.pendingVerification)
          putBoolean("applyOnNextLaunch", BipoPushStore.applyOnNextLaunch)
          val last = BipoPushStore.lastCheckAt
          if (last > 0) putDouble("lastCheckAt", last.toDouble()) else putNull("lastCheckAt")
          val interval = BipoPushStore.checkIntervalSeconds
          if (interval > 0) putDouble("checkIntervalSeconds", interval.toDouble()) else putNull("checkIntervalSeconds")
          putBoolean("isEmbedded", active == null)
          putArray("rolledBackArtifactIds", Arguments.fromList(BipoPushStore.rolledBackArtifactIds))
        },
      )
    } catch (e: Exception) {
      promise.reject("info_failed", e.message, e)
    }
  }

  @ReactMethod
  fun recordCheck(promise: Promise) {
    BipoPushStore.lastCheckAt = System.currentTimeMillis()
    promise.resolve(null)
  }

  @ReactMethod
  fun setCheckInterval(seconds: Double, promise: Promise) {
    BipoPushStore.checkIntervalSeconds = seconds.toLong()
    promise.resolve(null)
  }

  // ── Assets ─────────────────────────────────────────────────────────────────────────────────────

  private fun parseAssets(list: ReadableArray?): List<Asset> {
    if (list == null) return emptyList()
    return (0 until list.size()).map { i ->
      val entry = list.getMap(i) ?: throw UpdateError("bad_update", "Invalid asset entry")
      val path = entry.getString("path") ?: ""
      val hash = (entry.getString("sha256") ?: "").lowercase()
      if (path.isEmpty() || path.startsWith("/") || path.split("/").any { it == ".." || it == "." } || hash.length != 64) {
        throw UpdateError("bad_update", "Invalid asset entry")
      }
      val size = if (entry.hasKey("size") && entry.getType("size") == ReadableType.Number) entry.getDouble("size").toLong() else 0L
      Asset(path, hash, size)
    }
  }

  /**
   * Hashes this device does not have yet. Android compiles the images of the installed app into
   * resources, so they can't be copied from the APK: the first update downloads them once, and later
   * versions reuse them from the content store.
   */
  @ReactMethod
  fun missingAssets(assets: ReadableArray, promise: Promise) {
    executor.execute {
      try {
        val store = BipoPushStore.assetsDir()
        val missing = parseAssets(assets).map { it.sha256 }.filter { !File(store, it).isFile }.toSet()
        promise.resolve(Arguments.fromList(missing.toList()))
      } catch (e: UpdateError) {
        promise.reject(e.code, e.message, e)
      } catch (e: Exception) {
        promise.reject("assets_failed", e.message, e)
      }
    }
  }

  // ── Download → verify → stage ──────────────────────────────────────────────────────────────────

  /**
   * Downloads missing assets and the bundle (compressed, or a patch against the running bundle),
   * checks every SHA-256 and the signature (when the app has a key), then lays out `<artifactId>/index.android.bundle`
   * with its assets next to it and stages it. Nothing runs until `applyUpdate`.
   */
  @ReactMethod
  fun downloadUpdate(update: ReadableMap, promise: Promise) {
    executor.execute {
      try {
        val artifactId = update.getString("artifactId") ?: throw UpdateError("bad_update", "Missing update fields")
        val url = update.getString("url") ?: throw UpdateError("bad_update", "Missing update fields")
        val kind = update.getString("kind") ?: throw UpdateError("bad_update", "Missing update fields")
        val sha256 = update.getString("sha256")?.lowercase() ?: throw UpdateError("bad_update", "Missing update fields")
        val signature = if (update.hasKey("signature") && update.getType("signature") == ReadableType.String) update.getString("signature") else null
        if (!artifactId.matches(Regex("^[0-9a-fA-F-]{36}$"))) throw UpdateError("bad_update", "Invalid artifact id")
        if (artifactId.lowercase() in BipoPushStore.rolledBackArtifactIds.map { it.lowercase() }) {
          throw UpdateError("rolled_back", "This device rolled back from version $artifactId; it is not installed again")
        }
        val version = if (update.hasKey("version") && update.getType("version") == ReadableType.Number) update.getDouble("version").toInt() else 0
        val assets = parseAssets(if (update.hasKey("assets")) update.getArray("assets") else null)
        val assetUrls = mutableMapOf<String, String>()
        if (update.hasKey("assetUrls") && update.getType("assetUrls") == ReadableType.Map) {
          val map = update.getMap("assetUrls")!!
          val it = map.keySetIterator()
          while (it.hasNextKey()) {
            val key = it.nextKey()
            map.getString(key)?.let { link -> assetUrls[key] = link }
          }
        }
        val baseArtifactId = if (update.hasKey("baseArtifactId")) update.getString("baseArtifactId") else null
        // Sizes the update declares (JS before 0.3.4 doesn't pass them): nothing larger is read or built.
        val bundleLimit = limit(number(update, "bundleSize"), MAX_BUNDLE_BYTES)
        val downloadLimit = limit(number(update, "downloadSize"), MAX_DOWNLOAD_BYTES)

        // 1. Missing assets into the content store, each verified by hash.
        val store = BipoPushStore.assetsDir()
        var assetBytes = 0
        for (asset in assets) {
          val target = File(store, asset.sha256)
          if (target.isFile) continue
          val link = assetUrls[asset.sha256] ?: throw UpdateError("asset_missing", "No download link for asset ${asset.path}")
          val data = download(link, limit(asset.size, MAX_DOWNLOAD_BYTES))
          if (hex(data) != asset.sha256) throw UpdateError("integrity_failed", "Asset ${asset.path} does not match its hash")
          assetBytes += data.size
          writeAtomic(target, data)
        }

        // 2. Bundle: full or patch against the running bundle.
        val downloaded = download(url, downloadLimit)
        val bundle = materialize(kind, downloaded, baseArtifactId, bundleLimit)

        // 3. Integrity and authenticity of the whole release.
        verify(bundle, sha256, assets, signature)

        // 4. Lay out the release folder: React Native loads images relative to the bundle file.
        val dir = BipoPushStore.releaseDir(artifactId)
        dir.deleteRecursively()
        dir.mkdirs()
        writeAtomic(File(dir, BipoPushStore.BUNDLE_FILE), bundle)
        for (asset in assets) {
          val dest = File(dir, asset.path)
          dest.parentFile?.mkdirs()
          File(store, asset.sha256).copyTo(dest, overwrite = true)
        }
        val manifest = JSONArray()
        for (asset in assets) manifest.put(JSONObject().put("path", asset.path).put("sha256", asset.sha256))
        File(dir, "manifest.json").writeText(manifest.toString())

        BipoPushStore.setSlot("staged", BipoPushStore.Slot(artifactId, version))
        promise.resolve(
          Arguments.createMap().apply {
            putString("artifactId", artifactId)
            putInt("version", version)
            putInt("bundleSize", bundle.size)
            putInt("downloadedSize", downloaded.size + assetBytes)
            putInt("assetCount", assets.size)
          },
        )
      } catch (e: UpdateError) {
        promise.reject(e.code, e.message, e)
      } catch (e: OutOfMemoryError) {
        // Never crash the app over an update: it just isn't installed.
        Log.w("BipoPush", "install failed: out of memory", e)
        promise.reject("install_failed", "Not enough memory to install this update", e)
      } catch (e: Throwable) {
        Log.w("BipoPush", "install failed", e)
        promise.reject("install_failed", e.message ?: e.javaClass.simpleName, e)
      }
    }
  }

  private fun number(map: ReadableMap, key: String): Long =
    if (map.hasKey(key) && map.getType(key) == ReadableType.Number) map.getDouble(key).toLong() else 0L

  /** The declared size when there is one (never more than the absolute maximum), else the maximum. */
  private fun limit(declared: Long, max: Long): Long = if (declared in 1..max) declared else max

  /** Reads at most `limit` bytes: a larger body (or one that says so up front) is refused, not kept in memory. */
  private fun download(link: String, limit: Long): ByteArray {
    val conn = URL(link).openConnection() as HttpURLConnection
    conn.connectTimeout = 15_000
    conn.readTimeout = 60_000
    try {
      if (conn.responseCode != 200) throw UpdateError("download_failed", "HTTP ${conn.responseCode}")
      if (conn.contentLengthLong > limit) throw UpdateError("too_large", "The download is larger than the update declares")
      val out = java.io.ByteArrayOutputStream()
      conn.inputStream.use { input ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          total += read
          if (total > limit) throw UpdateError("too_large", "The download is larger than the update declares")
          out.write(buffer, 0, read)
        }
      }
      return out.toByteArray()
    } finally {
      conn.disconnect()
    }
  }

  private fun writeAtomic(target: File, data: ByteArray) {
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeBytes(data)
    if (!tmp.renameTo(target)) {
      target.delete()
      if (!tmp.renameTo(target)) throw UpdateError("install_failed", "Could not write ${target.name}")
    }
  }

  private fun materialize(kind: String, downloaded: ByteArray, baseArtifactId: String?, bundleLimit: Long): ByteArray {
    if (kind == "full") {
      return try {
        Core.decompress(downloaded, bundleLimit)
      } catch (e: IllegalStateException) {
        throw UpdateError("decompress_failed", e.message ?: "Corrupted update stream")
      }
    }
    if (kind != "patch") throw UpdateError("bad_update", "Unknown download kind $kind")
    val active = BipoPushStore.active
    val base = active?.let { BipoPushStore.bundleFile(it) }
    if (active == null || active.artifactId != baseArtifactId || base == null) {
      throw UpdateError("patch_base_mismatch", "The patch does not apply to the running bundle")
    }
    return try {
      // A raw patch holds the new bundle's bytes plus its steps: never much more than the bundle itself.
      Core.patch(base.readBytes(), Core.decompress(downloaded, bundleLimit * 2 + PATCH_OVERHEAD_BYTES), bundleLimit)
    } catch (e: IllegalStateException) {
      throw UpdateError("patch_failed", e.message ?: "Corrupt patch")
    }
  }

  private fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

  private fun hex(data: ByteArray): String = sha256(data).joinToString("") { "%02x".format(it) }

  /** Same canonical format as the CLI, the API and iOS (see manifestDigestHex). */
  private fun manifestDigest(bundleSha256: String, assets: List<Asset>): ByteArray {
    val sorted = assets.sortedWith { a, b -> compareBytes(a.path.toByteArray(), b.path.toByteArray()) }
    val text = buildString {
      append("bipopush-manifest-v1\nbundle ").append(bundleSha256).append('\n')
      for (a in sorted) append(a.sha256).append(' ').append(a.path).append('\n')
    }
    return sha256(text.toByteArray(Charsets.UTF_8))
  }

  private fun compareBytes(a: ByteArray, b: ByteArray): Int {
    for (i in 0 until minOf(a.size, b.size)) {
      val d = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff)
      if (d != 0) return d
    }
    return a.size - b.size
  }

  /**
   * BipoPushPublicKey (manifest meta-data), or CodePushPublicKey (strings.xml) in apps coming from CodePush /
   * RevoPush. None: releases aren't signed.
   */
  private fun signingKeyText(): String? {
    meta("BipoPushPublicKey")?.let { return it }
    val id = reactContext.resources.getIdentifier("CodePushPublicKey", "string", reactContext.packageName)
    return if (id != 0) reactContext.getString(id).takeIf { it.isNotBlank() } else null
  }

  /**
   * Integrity (SHA-256 of the bundle) and, when the app embeds a public key, authenticity: the signature over
   * the bundle digest, or over the manifest digest when the release has assets.
   */
  private fun verify(bundle: ByteArray, sha256: String, assets: List<Asset>, signature: String?) {
    val digest = sha256(bundle)
    val hexDigest = digest.joinToString("") { "%02x".format(it) }
    if (hexDigest != sha256) {
      throw UpdateError("integrity_failed", "SHA-256 mismatch: expected ${sha256.take(12)}…, got ${hexDigest.take(12)}…")
    }
    val keyText = signingKeyText() ?: return
    // A key that is there but can't be read must not turn the check off.
    val key =
      try {
        SigningKey.fromDer(Base64.decode(SigningKey.body(keyText), Base64.DEFAULT))
      } catch (_: IllegalArgumentException) {
        null
      } ?: throw UpdateError("invalid_public_key", "The public key in the app is not an ed25519 or RSA (2048+) key")
    val sig =
      signature?.let {
        try {
          Base64.decode(it, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
          null
        }
      } ?: throw UpdateError("signature_missing", "This app requires signed updates and the release is not signed")
    val signed = if (assets.isEmpty()) digest else manifestDigest(sha256, assets)
    if (!key.isValid(sig, signed)) throw UpdateError("signature_invalid", "Bundle signature is not valid for this app")
  }

  @ReactMethod
  fun applyUpdate(promise: Promise) {
    val applied = BipoPushStore.activateStaged()
    if (applied == null) {
      promise.reject("nothing_staged", "No downloaded update to apply")
      return
    }
    BipoPushStore.applyOnNextLaunch = false
    BipoPushStore.registerFonts()
    promise.resolve(Arguments.createMap().apply { putString("artifactId", applied.artifactId) })
    reload("apply ${applied.artifactId}")
  }

  /** Install mode "next launch": the staged bundle becomes active on the next cold start. */
  @ReactMethod
  fun applyOnNextLaunch(promise: Promise) {
    if (BipoPushStore.staged == null) {
      promise.reject("nothing_staged", "No downloaded update to apply")
      return
    }
    BipoPushStore.applyOnNextLaunch = true
    promise.resolve(null)
  }

  /** Previous OTA bundle if there is one, otherwise the embedded bundle. */
  @ReactMethod
  fun rollback(promise: Promise) {
    BipoPushStore.active?.let { BipoPushStore.rememberRolledBack(it.artifactId) }
    BipoPushStore.restorePrevious()
    promise.resolve(Arguments.createMap().apply { putString("artifactId", BipoPushStore.active?.artifactId) })
    reload("rollback")
  }

  @ReactMethod
  fun reset(promise: Promise) {
    BipoPushStore.reset()
    promise.resolve(null)
    reload("reset")
  }

  /** JS calls this once the app rendered. Returns install events to report (once). */
  @ReactMethod
  fun notifyAppReady(promise: Promise) {
    if (BipoPushStore.simulatingCrash) {
      promise.resolve(
        Arguments.createMap().apply {
          putNull("applied")
          putNull("crashRolledBack")
          putBoolean("simulatingCrash", true)
        },
      )
      return
    }
    val applied = if (BipoPushStore.pendingVerification) BipoPushStore.justApplied else null
    val rolledBack = BipoPushStore.crashRolledBack
    BipoPushStore.confirmBoot()
    BipoPushStore.justApplied = null
    BipoPushStore.crashRolledBack = null
    promise.resolve(
      Arguments.createMap().apply {
        putString("applied", applied)
        putString("crashRolledBack", rolledBack)
      },
    )
  }

  /** Test hook for the crash guard: makes the next cold start behave as if the app never confirmed. */
  @ReactMethod
  fun simulateCrashOnNextLaunch(promise: Promise) {
    if (BipoPushStore.active == null) {
      promise.reject("embedded", "The embedded bundle cannot be rolled back")
      return
    }
    BipoPushStore.simulatingCrash = true
    BipoPushStore.pendingVerification = true
    promise.resolve(null)
  }

  /**
   * Runs the now-active bundle. When React Native was started from the `current` symlink, the link is
   * re-pointed and the host reloads in place; when it runs the embedded bundle (first update) or goes
   * back to it, the bundle source changes, so the app process restarts. It also restarts on the old
   * architecture (the default up to React Native 0.75), where the ReactHost isn't the one running the app.
   */
  private fun reload(reason: String) {
    UiThreadUtil.runOnUiThread {
      val target = BipoPushStore.active
      val host = (reactContext.applicationContext as? ReactApplication)?.reactHost
      if (reactContext.isBridgeless && BipoPushStore.startedFromFile && target != null && host != null) {
        try {
          BipoPushStore.pointCurrentAt(target)
          // Images keep the same file:// URI across versions (…/current/drawable-*/…), so drop the
          // decoded copies, or the reloaded bundle would show the previous version's images.
          clearImageCaches()
          BipoPushStore.countReload(reactContext.lifecycleState == LifecycleState.RESUMED)
          host.reload("BipoPush $reason")
          return@runOnUiThread
        } catch (e: Exception) {
          Log.w("BipoPush", "in-place reload failed, restarting", e)
          BipoPushStore.uncountReload()
        }
      }
      restartProcess()
    }
  }

  /** Fresco (React Native's image pipeline), looked up reflectively so a missing or renamed class can't crash. */
  private fun clearImageCaches() {
    try {
      val pipeline = Class.forName("com.facebook.drawee.backends.pipeline.Fresco").getMethod("getImagePipeline").invoke(null)
      pipeline?.javaClass?.getMethod("clearMemoryCaches")?.invoke(pipeline)
    } catch (e: Exception) {
      Log.w("BipoPush", "could not clear the image cache", e)
    }
  }

  private fun restartProcess() {
    val launch = reactContext.packageManager.getLaunchIntentForPackage(reactContext.packageName) ?: return
    val restart = Intent.makeRestartActivityTask(launch.component)
    reactContext.startActivity(restart)
    Runtime.getRuntime().exit(0)
  }
}
