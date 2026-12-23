import BipoPushCore
import Compression
import CryptoKit
import Foundation
import React
import UIKit

@objc(BipoPushUpdater)
final class BipoPushUpdater: NSObject {
  @objc static func requiresMainQueueSetup() -> Bool { false }

  private let queue = DispatchQueue(label: "com.bipopush.updater")

  private static func plist(_ key: String) -> String? {
    guard let value = Bundle.main.object(forInfoDictionaryKey: key) as? String, !value.isEmpty, !value.hasPrefix("$(") else {
      return nil
    }
    return value
  }

  // MARK: - Info

  @objc func getInfo(_ resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    let active = BipoPushStore.active
    let staged = BipoPushStore.staged
    resolve([
      "platform": "ios",
      "appVersion": Self.plist("CFBundleShortVersionString") ?? "1.0.0",
      "buildNumber": Self.plist("CFBundleVersion") ?? "1",
      "bundleId": Bundle.main.bundleIdentifier ?? "",
      "deviceId": BipoPushStore.deviceId,
      "osVersion": UIDevice.current.systemVersion,
      "brand": "Apple",
      "model": ProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] ?? UIDevice.current.model,
      "appKey": Self.plist("BipoPushAppKey") as Any,
      "apiUrl": Self.plist("BipoPushApiUrl") as Any,
      "hasPublicKey": Self.signingKeyText != nil,
      "signingKey": Self.signingKeyText as Any,
      "currentArtifactId": active?.artifactId as Any,
      "currentVersion": active.map { $0.version } as Any,
      "stagedArtifactId": staged?.artifactId as Any,
      "stagedVersion": staged.map { $0.version } as Any,
      "previousArtifactId": BipoPushStore.previous?.artifactId as Any,
      "pendingVerification": BipoPushStore.pendingVerification,
      "applyOnNextLaunch": BipoPushStore.applyOnNextLaunch,
      "lastCheckAt": BipoPushStore.lastCheckAt > 0 ? BipoPushStore.lastCheckAt * 1000 : NSNull(),
      "checkIntervalSeconds": BipoPushStore.checkIntervalSeconds > 0 ? BipoPushStore.checkIntervalSeconds : NSNull(),
      "isEmbedded": active == nil,
      "rolledBackArtifactIds": BipoPushStore.rolledBackArtifactIds,
    ])
  }

  @objc func recordCheck(_ resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    BipoPushStore.lastCheckAt = Date().timeIntervalSince1970
    resolve(nil)
  }

  @objc func setCheckInterval(_ seconds: NSNumber, resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    BipoPushStore.checkIntervalSeconds = seconds.doubleValue
    resolve(nil)
  }

  // MARK: - Assets

  struct Asset {
    let path: String
    let sha256: String
    var size: Int = 0
  }

  /// Absolute ceilings, whatever an update declares: the API takes uploads up to 50 MiB.
  static let maxBundleBytes = 128 * 1024 * 1024
  static let maxDownloadBytes = 64 * 1024 * 1024
  static let patchOverheadBytes = 1024 * 1024

  /// The declared size when there is one (never more than the absolute maximum), else the maximum.
  static func limit(_ declared: Int, _ max: Int) -> Int { declared > 0 && declared <= max ? declared : max }

  private static func parseAssets(_ value: Any?) throws -> [Asset] {
    guard let list = value as? [[String: Any]] else { return [] }
    return try list.map { entry in
      guard let path = entry["path"] as? String, let hash = (entry["sha256"] as? String)?.lowercased(),
        !path.hasPrefix("/"), !path.split(separator: "/").contains(where: { $0 == ".." || $0 == "." })
      else { throw UpdateError(code: "bad_update", message: "Invalid asset entry") }
      return Asset(path: path, sha256: hash, size: (entry["size"] as? NSNumber)?.intValue ?? 0)
    }
  }

  private static func hex(_ data: Data) -> String {
    SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
  }

  /// Hashes this device does not have yet. Assets identical to the ones inside the installed app
  /// (same path and hash) are copied from it, so the first update does not re-download them.
  @objc func missingAssets(
    _ assets: NSArray,
    resolve: @escaping RCTPromiseResolveBlock,
    reject: @escaping RCTPromiseRejectBlock
  ) {
    queue.async {
      do {
        let list = try Self.parseAssets(assets)
        let store = try BipoPushStore.assetsDirectory()
        var missing = Set<String>()
        for asset in list {
          let target = store.appendingPathComponent(asset.sha256)
          if FileManager.default.fileExists(atPath: target.path) { continue }
          if let embedded = Bundle.main.resourceURL?.appendingPathComponent(asset.path),
            let data = try? Data(contentsOf: embedded), Self.hex(data) == asset.sha256
          {
            try? data.write(to: target, options: .atomic)
            continue
          }
          missing.insert(asset.sha256)
        }
        resolve(Array(missing))
      } catch let err as UpdateError {
        reject(err.code, err.message, nil)
      } catch {
        reject("assets_failed", error.localizedDescription, error)
      }
    }
  }

  // MARK: - Download → verify → stage

  /// Downloads missing assets and the bundle (compressed, or a patch against the running bundle),
  /// checks every SHA-256 and the signature (when the app has a key), then lays out `<artifactId>/main.jsbundle` with
  /// its `assets/` next to it and stages it. Nothing runs until `applyUpdate`.
  @objc func downloadUpdate(
    _ update: NSDictionary,
    resolve: @escaping RCTPromiseResolveBlock,
    reject: @escaping RCTPromiseRejectBlock
  ) {
    queue.async {
      var downloaded: [URL] = []
      defer { for url in downloaded { try? FileManager.default.removeItem(at: url) } }
      do {
        guard let artifactId = update["artifactId"] as? String,
          let urlString = update["url"] as? String, let url = URL(string: urlString),
          let kind = update["kind"] as? String,
          let sha256 = (update["sha256"] as? String)?.lowercased()
        else { throw UpdateError(code: "bad_update", message: "Missing update fields") }
        guard UUID(uuidString: artifactId) != nil else { throw UpdateError(code: "bad_update", message: "Invalid artifact id") }
        if BipoPushStore.rolledBackArtifactIds.contains(where: { $0.caseInsensitiveCompare(artifactId) == .orderedSame }) {
          throw UpdateError(code: "rolled_back", message: "This device rolled back from version \(artifactId); it is not installed again")
        }
        let signature = update["signature"] as? String
        let version = (update["version"] as? NSNumber)?.intValue ?? 0
        let assets = try Self.parseAssets(update["assets"])
        let assetUrls = update["assetUrls"] as? [String: String] ?? [:]
        // Sizes the update declares (JS before 0.3.4 doesn't pass them): nothing larger is read or built.
        let bundleLimit = Self.limit((update["bundleSize"] as? NSNumber)?.intValue ?? 0, Self.maxBundleBytes)
        let downloadLimit = Self.limit((update["downloadSize"] as? NSNumber)?.intValue ?? 0, Self.maxDownloadBytes)

        // 1. Missing assets into the content store, each verified by hash.
        let store = try BipoPushStore.assetsDirectory()
        var assetBytes = 0
        for asset in assets where !FileManager.default.fileExists(atPath: store.appendingPathComponent(asset.sha256).path) {
          guard let link = assetUrls[asset.sha256], let assetUrl = URL(string: link) else {
            throw UpdateError(code: "asset_missing", message: "No download link for asset \(asset.path)")
          }
          let file = try Self.downloadSync(assetUrl, limit: Self.limit(asset.size, Self.maxDownloadBytes))
          downloaded.append(file)
          let data = try Data(contentsOf: file)
          guard Self.hex(data) == asset.sha256 else {
            throw UpdateError(code: "integrity_failed", message: "Asset \(asset.path) does not match its hash")
          }
          assetBytes += data.count
          try data.write(to: store.appendingPathComponent(asset.sha256), options: .atomic)
        }

        // 2. Bundle: full or patch against the running bundle.
        let file = try Self.downloadSync(url, limit: downloadLimit)
        downloaded.append(file)
        let bundle = try Self.materialize(kind: kind, downloaded: file, baseArtifactId: update["baseArtifactId"] as? String, limit: bundleLimit)

        // 3. Integrity and authenticity of the whole release.
        try Self.verify(bundle: bundle, sha256: sha256, assets: assets, signature: signature)

        // 4. Lay out the release folder: React Native loads images relative to the bundle file.
        let dir = try BipoPushStore.bundlesDirectory().appendingPathComponent(artifactId, isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try bundle.write(to: dir.appendingPathComponent("main.jsbundle"), options: .atomic)
        for asset in assets {
          let dest = dir.appendingPathComponent(asset.path)
          try FileManager.default.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
          try FileManager.default.copyItem(at: store.appendingPathComponent(asset.sha256), to: dest)
        }
        let manifest = assets.map { ["path": $0.path, "sha256": $0.sha256] }
        try JSONSerialization.data(withJSONObject: manifest).write(to: dir.appendingPathComponent("manifest.json"))

        BipoPushStore.setSlot("staged", .init(artifactId: artifactId, version: version, fileName: "\(artifactId)/main.jsbundle"))
        resolve([
          "artifactId": artifactId,
          "version": version,
          "bundleSize": bundle.count,
          "downloadedSize": Self.size(file) + assetBytes,
          "assetCount": assets.count,
        ])
      } catch let err as UpdateError {
        reject(err.code, err.message, nil)
      } catch {
        reject("install_failed", error.localizedDescription, error)
      }
    }
  }

  /// Blocking download on the updater's background queue (never on the main thread).
  private static func downloadSync(_ url: URL, limit: Int) throws -> URL {
    let done = DispatchSemaphore(value: 0)
    var result: Result<URL, Error> = .failure(UpdateError(code: "download_failed", message: "No response"))
    URLSession.shared.downloadTask(with: url) { tmp, response, error in
      defer { done.signal() }
      if let error {
        result = .failure(error)
        return
      }
      guard let tmp, (response as? HTTPURLResponse)?.statusCode == 200 else {
        result = .failure(UpdateError(code: "download_failed", message: "HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0)"))
        return
      }
      // Larger than the update declares: refused before it is ever read into memory.
      if Self.size(tmp) > limit {
        result = .failure(UpdateError(code: "too_large", message: "The download is larger than the update declares"))
        return
      }
      // The temp file is deleted when this closure returns; keep a copy.
      let copy = FileManager.default.temporaryDirectory.appendingPathComponent("bipopush-\(UUID().uuidString)")
      do {
        try FileManager.default.moveItem(at: tmp, to: copy)
        result = .success(copy)
      } catch {
        result = .failure(error)
      }
    }.resume()
    done.wait()
    return try result.get()
  }

  struct UpdateError: Error {
    let code: String
    let message: String
  }

  private static func size(_ url: URL) -> Int {
    (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int) ?? 0
  }

  private static func materialize(kind: String, downloaded: URL, baseArtifactId: String?, limit: Int) throws -> Data {
    if kind == "full" {
      return try decompress(try Data(contentsOf: downloaded), limit: limit)
    }
    guard kind == "patch" else { throw UpdateError(code: "bad_update", message: "Unknown download kind \(kind)") }
    guard let active = BipoPushStore.active, active.artifactId == baseArtifactId, let base = BipoPushStore.fileURL(active) else {
      throw UpdateError(code: "patch_base_mismatch", message: "The patch does not apply to the running bundle")
    }
    // A raw patch holds the new bundle's bytes plus its steps: never much more than the bundle itself.
    let raw = try decompress(try Data(contentsOf: downloaded), limit: limit * 2 + patchOverheadBytes)
    return try applyPatch(old: try Data(contentsOf: base), raw: raw, limit: limit)
  }

  /// Rebuilds the new bundle from the running one and a raw patch with the native core (BipoPushCore.xcframework).
  static func applyPatch(old: Data, raw: Data, limit: Int = maxBundleBytes) throws -> Data {
    let size = raw.withUnsafeBytes { bipo_patch_size($0.bindMemory(to: UInt8.self).baseAddress, raw.count) }
    guard size >= 0 else {
      throw UpdateError(code: "patch_failed", message: String(cString: bipo_patch_error(Int32(BIPO_PATCH_BAD_HEADER))))
    }
    guard size <= Int64(limit) else {
      throw UpdateError(code: "too_large", message: "The patch builds a bundle larger than the update declares")
    }
    var out = Data(count: Int(size))
    let rc = out.withUnsafeMutableBytes { o in
      old.withUnsafeBytes { a in
        raw.withUnsafeBytes { p in
          bipo_patch(
            a.bindMemory(to: UInt8.self).baseAddress, old.count,
            p.bindMemory(to: UInt8.self).baseAddress, raw.count,
            o.bindMemory(to: UInt8.self).baseAddress, Int(size))
        }
      }
    }
    guard rc == 0 else { throw UpdateError(code: "patch_failed", message: String(cString: bipo_patch_error(rc))) }
    return out
  }

  /// Same canonical format as the CLI and the API (see manifestDigestHex).
  static func manifestDigest(bundleSha256: String, assets: [Asset]) -> Data {
    let lines = assets.sorted { $0.path.utf8.lexicographicallyPrecedes($1.path.utf8) }.map { "\($0.sha256) \($0.path)\n" }.joined()
    return Data(SHA256.hash(data: Data("bipopush-manifest-v1\nbundle \(bundleSha256)\n\(lines)".utf8)))
  }

  /// BipoPushPublicKey, or CodePushPublicKey in apps coming from CodePush / RevoPush. None: releases aren't signed.
  static var signingKeyText: String? { plist("BipoPushPublicKey") ?? plist("CodePushPublicKey") }

  /// Integrity (SHA-256 of the bundle) and, when the app embeds a public key, authenticity: the signature
  /// over the bundle digest, or over the manifest digest when the release has assets.
  private static func verify(bundle: Data, sha256: String, assets: [Asset], signature: String?) throws {
    let digest = Data(SHA256.hash(data: bundle))
    let hexDigest = digest.map { String(format: "%02x", $0) }.joined()
    guard hexDigest == sha256 else {
      throw UpdateError(code: "integrity_failed", message: "SHA-256 mismatch: expected \(sha256.prefix(12))…, got \(hexDigest.prefix(12))…")
    }
    guard let keyText = signingKeyText else { return }
    // A key that is there but can't be read must not turn the check off.
    guard let key = BipoPushSigningKey.parse(keyText) else {
      throw UpdateError(code: "invalid_public_key", message: "The public key in Info.plist is not an ed25519 or RSA (2048+) key")
    }
    guard let signature, let sig = Data(base64Encoded: signature) else {
      throw UpdateError(code: "signature_missing", message: "This app requires signed updates and the release is not signed")
    }
    let signed = assets.isEmpty ? digest : manifestDigest(bundleSha256: sha256, assets: assets)
    guard key.isValid(signature: sig, for: signed) else {
      throw UpdateError(code: "signature_invalid", message: "Bundle signature is not valid for this app")
    }
  }

  /// Compressed stream → bytes, failing as soon as the output passes `limit` (a hostile stream can't take the device's memory).
  private static func decompress(_ input: Data, limit: Int) throws -> Data {
    var stream = compression_stream(dst_ptr: UnsafeMutablePointer<UInt8>(bitPattern: 1)!, dst_size: 0, src_ptr: UnsafePointer<UInt8>(bitPattern: 1)!, src_size: 0, state: nil)
    guard compression_stream_init(&stream, COMPRESSION_STREAM_DECODE, COMPRESSION_BROTLI) == COMPRESSION_STATUS_OK else {
      throw UpdateError(code: "decompress_failed", message: "Could not start the decoder")
    }
    defer { compression_stream_destroy(&stream) }

    let chunk = 256 * 1024
    let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: chunk)
    defer { buffer.deallocate() }
    var output = Data()

    return try input.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> Data in
      stream.src_ptr = raw.bindMemory(to: UInt8.self).baseAddress!
      stream.src_size = input.count
      while true {
        stream.dst_ptr = buffer
        stream.dst_size = chunk
        let status = compression_stream_process(&stream, Int32(COMPRESSION_STREAM_FINALIZE.rawValue))
        output.append(buffer, count: chunk - stream.dst_size)
        if output.count > limit {
          throw UpdateError(code: "too_large", message: "The bundle is larger than the update declares")
        }
        switch status {
        case COMPRESSION_STATUS_OK: continue
        case COMPRESSION_STATUS_END: return output
        default: throw UpdateError(code: "decompress_failed", message: "Corrupted update stream")
        }
      }
    }
  }

  // MARK: - Apply / rollback

  @objc func applyUpdate(_ resolve: RCTPromiseResolveBlock, reject: RCTPromiseRejectBlock) {
    guard let applied = BipoPushStore.activateStaged() else {
      reject("nothing_staged", "No downloaded update to apply", nil)
      return
    }
    BipoPushStore.applyOnNextLaunch = false
    BipoPushStore.registerFonts()
    resolve(["artifactId": applied.artifactId])
    Self.reload("apply \(applied.artifactId)")
  }

  /// Install mode "next launch": the staged bundle becomes active on the next cold start.
  @objc func applyOnNextLaunch(_ resolve: RCTPromiseResolveBlock, reject: RCTPromiseRejectBlock) {
    guard BipoPushStore.staged != nil else {
      reject("nothing_staged", "No downloaded update to apply", nil)
      return
    }
    BipoPushStore.applyOnNextLaunch = true
    resolve(nil)
  }

  /// Previous OTA bundle if there is one, otherwise the embedded bundle.
  @objc func rollback(_ resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    if let current = BipoPushStore.active { BipoPushStore.rememberRolledBack(current.artifactId) }
    BipoPushStore.restorePrevious()
    resolve(["artifactId": BipoPushStore.active?.artifactId as Any])
    Self.reload("rollback")
  }

  @objc func reset(_ resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    BipoPushStore.reset()
    resolve(nil)
    Self.reload("reset")
  }

  /// JS calls this once the app rendered. Returns install events to report (once).
  @objc func notifyAppReady(_ resolve: RCTPromiseResolveBlock, reject _: RCTPromiseRejectBlock) {
    if BipoPushStore.simulatingCrash {
      resolve(["applied": NSNull(), "crashRolledBack": NSNull(), "simulatingCrash": true])
      return
    }
    let applied = BipoPushStore.pendingVerification ? BipoPushStore.justApplied : nil
    let rolledBack = BipoPushStore.crashRolledBack
    BipoPushStore.confirmBoot()
    BipoPushStore.justApplied = nil
    BipoPushStore.crashRolledBack = nil
    resolve(["applied": applied as Any, "crashRolledBack": rolledBack as Any])
  }

  /// Test hook for the crash guard: makes the next cold start behave as if the app never confirmed.
  @objc func simulateCrashOnNextLaunch(_ resolve: RCTPromiseResolveBlock, reject: RCTPromiseRejectBlock) {
    guard BipoPushStore.active != nil else {
      reject("embedded", "The embedded bundle cannot be rolled back", nil)
      return
    }
    BipoPushStore.simulatingCrash = true
    BipoPushStore.pendingVerification = true
    resolve(nil)
  }

  private static func reload(_ reason: String) {
    DispatchQueue.main.async {
      BipoPushStore.countReload()
      RCTTriggerReloadCommandListeners("BipoPush \(reason)")
    }
  }
}
