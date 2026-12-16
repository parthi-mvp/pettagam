package com.pettagam.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import com.pettagam.app.App
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * expo-secure-store's replacement: values encrypted with an AES-GCM key that never leaves the Android
 * Keystore; the ciphertext (iv + data, base64) sits in private SharedPreferences.
 */
object SecureStore {
  private const val ALIAS = "pettagam.securestore"
  private val prefs by lazy { App.ctx.getSharedPreferences("securestore", Context.MODE_PRIVATE) }

  @Synchronized
  private fun key(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    gen.init(
      KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build(),
    )
    return gen.generateKey()
  }

  fun getItem(key: String): String? {
    val stored = prefs.getString(key, null) ?: return null
    return try {
      val bytes = Base64.decode(stored, Base64.NO_WRAP)
      val c = Cipher.getInstance("AES/GCM/NoPadding")
      c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
      String(c.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
      // Keystore key lost (e.g. restored onto another phone): the value can't be read; treat as unset.
      Log.w("SecureStore", "can't decrypt $key", e)
      null
    }
  }

  fun setItem(key: String, value: String) {
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE, key())
    val out = c.iv + c.doFinal(value.toByteArray(Charsets.UTF_8))
    prefs.edit(commit = true) { putString(key, Base64.encodeToString(out, Base64.NO_WRAP)) }
  }

  fun deleteItem(key: String) = prefs.edit(commit = true) { remove(key) }
}
