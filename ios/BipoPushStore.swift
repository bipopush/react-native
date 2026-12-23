import CoreText
import CryptoKit
import Foundation
import Security
import UIKit

/// Persisted OTA state. Read by the AppDelegate at launch to pick the JS bundle,
/// and by the native module to stage, activate and roll back bundles.
@objc(BipoPushStore)
public final class BipoPushStore: NSObject {
  private static let defaults = UserDefaults.standard
  private static let prefix = "bipopush."

  struct Slot {
    let artifactId: String
    let version: Int
    let fileName: String

    var dictionary: [String: Any] { ["artifactId": artifactId, "version": version, "fileName": fileName] }

    init(artifactId: String, version: Int, fileName: String) {
      self.artifactId = artifactId
      self.version = version
      self.fileName = fileName
    }

    init?(_ value: Any?) {
      guard let d = value as? [String: Any],
        let id = d["artifactId"] as? String,
        let file = d["fileName"] as? String
      else { return nil }
      artifactId = id
      version = d["version"] as? Int ?? 0
      fileName = file
    }
  }

  static func bundlesDirectory() throws -> URL {
    let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
    let dir = base.appendingPathComponent("BipoPush/bundles", isDirectory: true)
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    return dir
  }

  /// Content-addressed asset files (by SHA-256), shared by every downloaded version.
  static func assetsDirectory() throws -> URL {
    let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
    let dir = base.appendingPathComponent("BipoPush/assets", isDirectory: true)
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    return dir
  }

  static func fileURL(_ slot: Slot) -> URL? {
    guard let dir = try? bundlesDirectory() else { return nil }
    let url = dir.appendingPathComponent(slot.fileName)
    return FileManager.default.fileExists(atPath: url.path) ? url : nil
  }

  static func slot(_ name: String) -> Slot? { Slot(defaults.object(forKey: prefix + name)) }

  static func setSlot(_ name: String, _ slot: Slot?) {
    if let slot { defaults.set(slot.dictionary, forKey: prefix + name) } else { defaults.removeObject(forKey: prefix + name) }
  }

  static var active: Slot? { slot("active") }
  static var previous: Slot? { slot("previous") }
  static var staged: Slot? { slot("staged") }

  static var pendingVerification: Bool {
    get { defaults.bool(forKey: prefix + "pending") }
    set { defaults.set(newValue, forKey: prefix + "pending") }
  }

  private static var pendingBoots: Int {
    get { defaults.integer(forKey: prefix + "pendingBoots") }
    set { defaults.set(newValue, forKey: prefix + "pendingBoots") }
  }

  /// Release activated by the last `applyUpdate`, reported to the API once JS confirms it booted.
  static var justApplied: String? {
    get { defaults.string(forKey: prefix + "justApplied") }
    set { defaults.set(newValue, forKey: prefix + "justApplied") }
  }

  /// Release dropped by an automatic crash rollback, reported once on the next healthy boot.
  static var crashRolledBack: String? {
    get { defaults.string(forKey: prefix + "crashRolledBack") }
    set { defaults.set(newValue, forKey: prefix + "crashRolledBack") }
  }

  private static let rolledBackKept = 20

  /// Releases this device rolled back from (crash guard or the app's own rollback), newest last. Sent with every
  /// check and refused by `downloadUpdate`, so a lost report can't bring one back.
  static var rolledBackArtifactIds: [String] {
    defaults.stringArray(forKey: prefix + "rolledBack") ?? []
  }

  static func rememberRolledBack(_ artifactId: String) {
    let list = rolledBackArtifactIds.filter { $0 != artifactId } + [artifactId]
    defaults.set(Array(list.suffix(rolledBackKept)), forKey: prefix + "rolledBack")
  }

  /// Test hook: ignore notifyAppReady() until the crash guard rolls back, as if the bundle kept crashing.
  static var simulatingCrash: Bool {
    get { defaults.bool(forKey: prefix + "simulatingCrash") }
    set { defaults.set(newValue, forKey: prefix + "simulatingCrash") }
  }

  /// Activate the staged bundle on the next cold start (install mode "next launch").
  static var applyOnNextLaunch: Bool {
    get { defaults.bool(forKey: prefix + "applyOnNextLaunch") }
    set { defaults.set(newValue, forKey: prefix + "applyOnNextLaunch") }
  }

  /// Minimum time between automatic checks the server last asked for (seconds; 0 = not known yet), kept across
  /// launches: an app over its plan's limits is asked to check rarely.
  static var checkIntervalSeconds: Double {
    get { defaults.double(forKey: prefix + "checkInterval") }
    set { defaults.set(newValue, forKey: prefix + "checkInterval") }
  }

  /// Last automatic check (seconds since 1970), so the minimum interval survives restarts.
  static var lastCheckAt: Double {
    get { defaults.double(forKey: prefix + "lastCheckAt") }
    set { defaults.set(newValue, forKey: prefix + "lastCheckAt") }
  }

  /// One id per device for this app, kept once created. It is also kept in the Keychain, which survives
  /// uninstalling the app, so a reinstall doesn't count as a second device; without one, it comes from
  /// identifierForVendor. Only a hash leaves the device, never the identifier itself.
  static var deviceId: String {
    if let id = defaults.string(forKey: prefix + "deviceId") { return id }
    // UIDevice belongs to the main thread; recoverIfNeeded() creates the id there at launch.
    let vendorId = Thread.isMainThread ? UIDevice.current.identifierForVendor?.uuidString : nil
    let id = keychainDeviceId() ?? vendorId.map(hashedDeviceId) ?? UUID().uuidString.lowercased()
    saveKeychainDeviceId(id)
    defaults.set(id, forKey: prefix + "deviceId")
    return id
  }

  private static let keychainQuery: [String: Any] = [
    kSecClass as String: kSecClassGenericPassword,
    kSecAttrService as String: "com.bipopush.device",
    kSecAttrAccount as String: "deviceId",
  ]

  private static func keychainDeviceId() -> String? {
    var query = keychainQuery
    query[kSecReturnData as String] = true
    var item: CFTypeRef?
    guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
    return String(data: data, encoding: .utf8)
  }

  private static func saveKeychainDeviceId(_ id: String) {
    SecItemDelete(keychainQuery as CFDictionary)
    var item = keychainQuery
    item[kSecValueData as String] = Data(id.utf8)
    // Never restored onto another phone from a backup.
    item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
    SecItemAdd(item as CFDictionary, nil)
  }

  /// Same derivation as Android: the first 32 hex digits of SHA-256("bipopush:" + native id).
  static func hashedDeviceId(_ nativeId: String) -> String {
    SHA256.hash(data: Data("bipopush:\(nativeId.lowercased())".utf8)).prefix(16).map { String(format: "%02x", $0) }.joined()
  }

  // MARK: - AppDelegate entry points

  /// URL of the OTA bundle to run, or nil to use the embedded bundle.
  @objc public static func activeBundleURL() -> URL? {
    dropBundlesFromOtherBuild()
    guard let active else { return nil }
    return fileURL(active)
  }

  /// The installed build: version, build number and the embedded bundle's date (it changes with every build).
  static func currentNativeBuild() -> String {
    let info = Bundle.main.infoDictionary ?? [:]
    let file = Bundle.main.url(forResource: "main", withExtension: "jsbundle") ?? Bundle.main.executableURL
    let date = file.flatMap { try? FileManager.default.attributesOfItem(atPath: $0.path)[.modificationDate] as? Date }
    return "\(info["CFBundleShortVersionString"] ?? "")|\(info["CFBundleVersion"] ?? "")|\(Int(date?.timeIntervalSince1970 ?? 0))"
  }

  /// Downloaded bundles belong to the build that downloaded them. After an App Store update (or any new build)
  /// they are dropped: they were made for the old native code, and the new build carries its own bundle.
  static func dropBundlesFromOtherBuild() {
    let build = currentNativeBuild()
    let known = defaults.string(forKey: prefix + "nativeBuild")
    if known == build { return }
    if active != nil || staged != nil || previous != nil {
      NSLog("[BipoPush] new app build — dropping the updates downloaded by the previous one")
      reset()
      lastCheckAt = 0
    }
    defaults.set(build, forKey: prefix + "nativeBuild")
  }

  /// Call once per cold start, before React Native boots. If a freshly applied bundle never
  /// confirmed `notifyAppReady()` (it crashed or hung), go back to the previous bundle.
  @objc public static func recoverIfNeeded() {
    // Creates the id on the main thread, and copies an id from before the Keychain into it.
    let id = deviceId
    if keychainDeviceId() != id { saveKeychainDeviceId(id) }
    dropBundlesFromOtherBuild()
    if pendingVerification {
      // A background launch (silent push, background fetch) draws nothing, so the bundle cannot confirm: not a try.
      if Thread.isMainThread && UIApplication.shared.applicationState == .background {
        registerFonts()
        return
      }
      pendingBoots += 1
      // The first boot after applying is expected to be pending; a second one means it never confirmed.
      if pendingBoots >= 2, let failed = active {
        NSLog("[BipoPush] bundle %@ did not confirm notifyAppReady — rolling back", failed.artifactId)
        crashRolledBack = failed.artifactId
        rememberRolledBack(failed.artifactId)
        simulatingCrash = false
        restorePrevious()
      }
    } else if applyOnNextLaunch {
      // Install mode "next launch": the update downloaded earlier starts now. Count this boot, so a
      // crash right away is rolled back on the following launch.
      applyOnNextLaunch = false
      if activateStaged() != nil { pendingBoots = 1 }
    }
    registerFonts()
  }

  /// A bundle applied right away starts in this process, so this is its first launch: if it crashes, the next one
  /// rolls back. Not counted in the background, where it draws nothing. Call on the main thread.
  static func countReload() {
    guard pendingVerification, pendingBoots == 0, UIApplication.shared.applicationState != .background else { return }
    pendingBoots = 1
  }

  /// Registers the fonts the JS bundle requires (.ttf / .otf) so `fontFamily` works with no native font
  /// setup: from the active release, or from the app's `assets/` folder when running the embedded bundle.
  static func registerFonts() {
    let dir: URL
    if let active {
      guard let bundle = fileURL(active) else { return }
      dir = bundle.deletingLastPathComponent()
      guard dir.lastPathComponent == active.artifactId else { return }
    } else {
      guard let resources = Bundle.main.resourceURL else { return }
      dir = resources.appendingPathComponent("assets", isDirectory: true)
    }
    guard let files = FileManager.default.enumerator(at: dir, includingPropertiesForKeys: nil) else { return }
    for case let url as URL in files where ["ttf", "otf"].contains(url.pathExtension.lowercased()) {
      var error: Unmanaged<CFError>?
      if !CTFontManagerRegisterFontsForURL(url as CFURL, .process, &error) {
        // Already registered (e.g. after a reload) is fine.
        error?.release()
      }
    }
  }

  // MARK: - Transitions

  static func activateStaged() -> Slot? {
    guard let staged, fileURL(staged) != nil else { return nil }
    setSlot("previous", active)
    setSlot("active", staged)
    setSlot("staged", nil)
    pendingVerification = true
    pendingBoots = 0
    justApplied = staged.artifactId
    return staged
  }

  /// Back to the previous OTA bundle if it still exists, otherwise to the embedded bundle.
  static func restorePrevious() {
    let prev = previous.flatMap { fileURL($0) != nil ? $0 : nil }
    setSlot("active", prev)
    setSlot("previous", nil)
    pendingVerification = false
    pendingBoots = 0
    justApplied = nil
  }

  static func reset() {
    for name in ["active", "previous", "staged"] { setSlot(name, nil) }
    applyOnNextLaunch = false
    pendingVerification = false
    pendingBoots = 0
    justApplied = nil
    removeUnusedFiles()
  }

  static func confirmBoot() {
    pendingVerification = false
    pendingBoots = 0
    removeUnusedFiles()
  }

  /// Deletes bundle folders that are not active, previous or staged, and assets none of them use.
  static func removeUnusedFiles() {
    let slots = [active, previous, staged].compactMap { $0 }
    if let dir = try? bundlesDirectory(), let entries = try? FileManager.default.contentsOfDirectory(atPath: dir.path) {
      // A slot is either "<id>/main.jsbundle" (with assets) or "<id>.hbc" (older layout).
      let keep = Set(slots.map { $0.fileName.split(separator: "/").first.map(String.init) ?? $0.fileName })
      for entry in entries where !keep.contains(entry) {
        try? FileManager.default.removeItem(at: dir.appendingPathComponent(entry))
      }
    }
    guard let assetsDir = try? assetsDirectory(), let stored = try? FileManager.default.contentsOfDirectory(atPath: assetsDir.path) else { return }
    var used = Set<String>()
    for slot in slots {
      guard let bundle = fileURL(slot) else { continue }
      let manifest = bundle.deletingLastPathComponent().appendingPathComponent("manifest.json")
      if let data = try? Data(contentsOf: manifest), let list = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
        for entry in list { if let hash = entry["sha256"] as? String { used.insert(hash) } }
      }
    }
    for hash in stored where !used.contains(hash) {
      try? FileManager.default.removeItem(at: assetsDir.appendingPathComponent(hash))
    }
  }
}
