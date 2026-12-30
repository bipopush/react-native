import CryptoKit
import Foundation
import Security

/// Release signing key embedded in the app. BipoPush keys are ed25519; RSA keys (SHA-256, PKCS#1 v1.5) come
/// from CodePush / RevoPush (`CodePushPublicKey`) and Expo projects, so they keep the key they already ship.
enum BipoPushSigningKey {
  case ed25519(Curve25519.Signing.PublicKey)
  case rsa(SecKey)

  /// Raw ed25519 (32 bytes, base64), or an RSA public key as PEM / base64 DER (SubjectPublicKeyInfo or PKCS#1).
  static func parse(_ text: String) -> BipoPushSigningKey? {
    // Headers cut by pattern, not by line: a key pasted on one line keeps its header on the same line as the body.
    let body = text.replacingOccurrences(of: "-----[A-Z ]+-----", with: "", options: .regularExpression)
      .components(separatedBy: .whitespacesAndNewlines).joined()
    guard let der = Data(base64Encoded: body) else { return nil }
    if der.count == 32 {
      return (try? Curve25519.Signing.PublicKey(rawRepresentation: der)).map { .ed25519($0) }
    }
    let attributes: [CFString: Any] = [kSecAttrKeyType: kSecAttrKeyTypeRSA, kSecAttrKeyClass: kSecAttrKeyClassPublic]
    guard let key = SecKeyCreateWithData((rsaPublicKey(spki: der) ?? der) as CFData, attributes as CFDictionary, nil),
      SecKeyGetBlockSize(key) * 8 >= 2048
    else { return nil }
    return .rsa(key)
  }

  /// The PKCS#1 RSAPublicKey inside a SubjectPublicKeyInfo's BIT STRING (what SecKeyCreateWithData takes).
  static func rsaPublicKey(spki: Data) -> Data? {
    let b = [UInt8](spki)
    var i = 0
    func header(_ tag: UInt8) -> Int? {
      guard i < b.count, b[i] == tag else { return nil }
      i += 1
      guard i < b.count else { return nil }
      var length = Int(b[i])
      i += 1
      if length & 0x80 != 0 {
        let n = length & 0x7f
        guard n > 0, n <= 4, i + n <= b.count else { return nil }
        length = 0
        for _ in 0..<n {
          length = (length << 8) | Int(b[i])
          i += 1
        }
      }
      return i + length <= b.count ? length : nil
    }
    guard header(0x30) != nil, let algorithm = header(0x30) else { return nil }
    i += algorithm
    guard let bits = header(0x03), bits > 1, b[i] == 0 else { return nil }
    return Data(b[(i + 1)..<(i + bits)])
  }

  /// `message` is the raw 32-byte digest the CLI signed (bundle, or manifest with assets).
  func isValid(signature: Data, for message: Data) -> Bool {
    switch self {
    case .ed25519(let key):
      return key.isValidSignature(signature, for: message)
    case .rsa(let key):
      return SecKeyVerifySignature(key, .rsaSignatureMessagePKCS1v15SHA256, message as CFData, signature as CFData, nil)
    }
  }
}
