package com.pettagam.app.sync

// Password encryption for backups, byte-compatible with the Expo app's (@noble scrypt + AES-256-GCM).
//
// AES-256-GCM: authenticated, so a wrong password or a changed file is detected, never misread.
// The key comes from the password through scrypt, which is slow on purpose: every guess costs the
// same work. Randomness is passed in, so this file runs anywhere (unit-tested on the JVM).

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.generators.SCrypt
import org.json.JSONObject
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

typealias RandomBytes = (Int) -> ByteArray

private val secure = SecureRandom()
/** expo-crypto's getRandomBytes. */
val randomBytes: RandomBytes = { n -> ByteArray(n).also { secure.nextBytes(it) } }

data class Kdf(val N: Int, val r: Int, val p: Int) {
  fun toJson(): JSONObject = JSONObject().put("N", N).put("r", r).put("p", p)
}

/** scrypt cost: 16 MB and about a second on a phone. Stored with each file, so it can rise later. */
val KDF = Kdf(16384, 8, 1)

/** A password-protected backup file (the restore screen recognises it by `app`). */
data class Sealed(val app: String = "pettagam-backup", val v: Int = 1, val kdf: Kdf, val salt: String, val iv: String, val data: String) {
  fun toJson(): JSONObject = JSONObject().put("app", app).put("v", v)
    .put("kdf", JSONObject().put("name", "scrypt").put("N", kdf.N).put("r", kdf.r).put("p", kdf.p).put("salt", salt)).put("iv", iv).put("data", data)
}

/** Data encrypted with an already-derived key (Drive files, once the sync password is entered). */
data class KeySealed(val enc: String = "aes-256-gcm", val iv: String, val data: String) {
  fun toJson(): JSONObject = JSONObject().put("enc", enc).put("iv", iv).put("data", data)
}

class WrongPasswordError : Exception("Wrong password, or the file is damaged")

fun toBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
fun fromBase64(b64: String): ByteArray = Base64.getDecoder().decode(b64)

/** A 256-bit key from a password and salt. */
suspend fun deriveKey(password: String, salt: ByteArray, kdf: Kdf = KDF): ByteArray = withContext(Dispatchers.Default) {
  SCrypt.generate(Normalizer.normalize(password, Normalizer.Form.NFKC).toByteArray(Charsets.UTF_8), salt, kdf.N, kdf.r, kdf.p, 32)
}

private fun gcm(mode: Int, key: ByteArray, iv: ByteArray) =
  Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

/** Encrypt text with a key: fresh random IV each time. Ciphertext then the 16-byte tag, as @noble/ciphers writes it. */
fun sealWithKey(text: String, key: ByteArray, random: RandomBytes): KeySealed {
  val iv = random(12)
  return KeySealed(iv = toBase64(iv), data = toBase64(gcm(Cipher.ENCRYPT_MODE, key, iv).doFinal(text.toByteArray(Charsets.UTF_8))))
}

fun openWithKey(box: KeySealed, key: ByteArray): String = try {
  String(gcm(Cipher.DECRYPT_MODE, key, fromBase64(box.iv)).doFinal(fromBase64(box.data)), Charsets.UTF_8)
} catch (_: Exception) {
  throw WrongPasswordError()
}

/** Encrypt text with a password: its own salt and key. */
suspend fun seal(text: String, password: String, random: RandomBytes): Sealed {
  val salt = random(16)
  val box = sealWithKey(text, deriveKey(password, salt), random)
  return Sealed(kdf = KDF, salt = toBase64(salt), iv = box.iv, data = box.data)
}

suspend fun open(file: Sealed, password: String): String =
  openWithKey(KeySealed(iv = file.iv, data = file.data), deriveKey(password, fromBase64(file.salt), file.kdf))

fun isSealed(x: Any?): Boolean = x is JSONObject && x.opt("app") == "pettagam-backup" && (x.opt("v") as? Number)?.toInt() == 1
fun isKeySealed(x: Any?): Boolean = x is JSONObject && x.opt("enc") == "aes-256-gcm"

fun sealedOf(o: JSONObject): Sealed {
  val k = o.getJSONObject("kdf")
  return Sealed(o.getString("app"), o.getInt("v"), Kdf(k.getInt("N"), k.getInt("r"), k.getInt("p")), k.getString("salt"), o.getString("iv"), o.getString("data"))
}

fun keySealedOf(o: JSONObject) = KeySealed(o.getString("enc"), o.getString("iv"), o.getString("data"))
