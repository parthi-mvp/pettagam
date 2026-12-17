package com.pettagam.app.lib

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** A photo as base64 JPEG for the AI, upright. Only a very large one is scaled down, so decoding it can't run out of memory. */
fun photoBase64(ctx: Context, uri: Uri, maxSide: Int = 4096, quality: Int = 50): String {
  val r = ctx.contentResolver
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  r.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
  var sample = 1
  while (max(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
  var bmp = r.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
  val deg = runCatching { r.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
  if (deg != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
  return jpegBase64(bmp, maxSide, quality)
}

// shortcut: quality 50 keeps a bill's upload to roughly 0.5-2 MB; resize further if providers reject big photos.
fun jpegBase64(bitmap: Bitmap, maxSide: Int, quality: Int): String {
  val side = max(bitmap.width, bitmap.height)
  val bmp = if (side <= maxSide) bitmap else Bitmap.createScaledBitmap(bitmap, max(1, bitmap.width * maxSide / side), max(1, bitmap.height * maxSide / side), true)
  val out = ByteArrayOutputStream()
  bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
  return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
