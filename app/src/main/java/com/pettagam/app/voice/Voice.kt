package com.pettagam.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * The phone's own speech recogniser and voice, for the AI chat. Main thread only. Never logs what was said.
 * phase: "idle" | "listening" | "thinking" | "speaking". lang: "en" | "ta".
 * Recording and speaking never overlap: each one stops the other first.
 */
class Voice(context: Context) {
  private val ctx = context.applicationContext
  var phase by mutableStateOf("idle"); private set
  /** What the recogniser has heard so far in this round. */
  var partial by mutableStateOf(""); private set
  /** Mic loudness, 0..1, while listening. */
  var level by mutableFloatStateOf(0f); private set
  /** Something the user has to act on (network, language, mic). Cleared by the next listen. */
  var error by mutableStateOf<String?>(null); private set
  /** A quiet note ("Didn’t catch that", no Tamil voice). Stays until something is heard. */
  var hint by mutableStateOf<String?>(null); private set
  /** False when the phone has no speech recogniser at all: type instead. */
  val canListen = SpeechRecognizer.isRecognitionAvailable(ctx) || (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx))

  private val main = Handler(Looper.getMainLooper())
  private var destroyed = false

  // ---- Listening ----

  private var rec: SpeechRecognizer? = null
  private var recOnDevice = false
  /** Languages the on-device recogniser refused: those use the default (online) one. */
  private val noOnDevice = mutableSetOf<String>()
  private var lang = "en"
  private var onFinal: (String) -> Unit = {}
  private var onSilence: () -> Unit = {}
  private var retried = false

  /** Listen for one question. `onFinal(text)` when it ends with words, `onSilence()` when nothing was heard. */
  fun listen(lang: String, onFinal: (String) -> Unit, onSilence: () -> Unit) {
    if (destroyed) return
    quiet()
    this.lang = lang; this.onFinal = onFinal; this.onSilence = onSilence
    error = null; partial = ""
    if (!canListen) { error = "Voice input isn’t available on this phone. Type instead."; return }
    val r = recogniser()
    phase = "listening"
    r.startListening(
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag(lang))
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName),
    )
  }

  /** Stop recording now and send what was heard (results follow through `onFinal` / `onSilence`). */
  fun finishListening() { if (phase == "listening") rec?.stopListening() }

  /** The AI is working: no recording, no speech. */
  fun thinking() { quiet(); phase = "thinking" }

  /** Stop recording and speaking; back to idle. */
  fun stop() = quiet()

  /** On-device when the phone has it (Android 12+) and it hasn't refused this language, else the default recogniser. */
  private fun recogniser(): SpeechRecognizer {
    val onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) && tag(lang) !in noOnDevice
    rec?.let { if (recOnDevice == onDevice) return it; it.destroy() }
    recOnDevice = onDevice
    val r = if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
    r.setRecognitionListener(listener)
    rec = r
    return r
  }

  private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

  private val listener = object : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) { if (phase == "listening") level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { level = 0f }
    override fun onPartialResults(partialResults: Bundle?) {
      if (phase != "listening") return
      val p = first(partialResults)
      if (!p.isNullOrBlank()) { partial = p; hint = null }
    }
    override fun onResults(results: Bundle?) { if (phase == "listening") finish(first(results)?.takeIf { it.isNotBlank() } ?: partial) }
    override fun onError(error: Int) { if (phase == "listening") failed(error) }
    override fun onEvent(eventType: Int, params: Bundle?) {}
  }

  private fun finish(text: String) {
    phase = "idle"; level = 0f; retried = false
    if (text.isBlank()) { hint = if (lang == "ta") "Didn’t catch that. Try again in Tamil." else "Didn’t catch that."; onSilence() } else onFinal(text.trim())
  }

  private fun stopWith(message: String) { phase = "idle"; level = 0f; error = message }

  private fun failed(code: Int) {
    when (code) {
      SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(partial)
      SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
        if (retried) return stopWith("Speech recognition is busy. Tap the mic to try again.")
        retried = true
        rec?.destroy(); rec = null; phase = "idle"
        listen(lang, onFinal, onSilence)
      }
      SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
      SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ->
        stopWith("Speech needs an internet connection right now. Try again, or type instead.")
      SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
        // The on-device one can't do this language (no Android 12 query for it): retry once with the default one.
        if (recOnDevice && SpeechRecognizer.isRecognitionAvailable(ctx) && noOnDevice.add(tag(lang))) { phase = "idle"; return listen(lang, onFinal, onSilence) }
        stopWith(
          if (lang == "ta") "Tamil speech isn’t set up on this phone. Add Tamil to your phone’s voice typing, or type instead."
          else "English (India) speech isn’t set up on this phone. Add it to your phone’s voice typing, or type instead.",
        )
      }
      SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> stopWith("Pettagam can’t use the microphone. Allow it in Settings, or type instead.")
      SpeechRecognizer.ERROR_AUDIO -> stopWith("The microphone is in use by something else. Try again in a moment.")
      SpeechRecognizer.ERROR_CLIENT -> { phase = "idle"; level = 0f } // some phones send this after a stop; nothing to tell
      else -> stopWith("Voice stopped. Tap the mic to try again.")
    }
  }

  // ---- Speaking ----

  private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
  private val audio = ctx.getSystemService(AudioManager::class.java)
  private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs)
    .setOnAudioFocusChangeListener({ change -> if (change < 0 && phase == "speaking") quiet() }, main).build()
  private var ttsOk: Boolean? = null
  private var pending: (() -> Unit)? = null
  private var utterance = 0
  private var lastId = ""
  private var done: () -> Unit = {}
  private var toldNoVoice = false

  private val tts = TextToSpeech(ctx) { status ->
    main.post {
      if (destroyed) return@post
      ttsOk = status == TextToSpeech.SUCCESS
      pending?.invoke(); pending = null
    }
  }.apply {
    setAudioAttributes(attrs)
    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onStart(utteranceId: String?) {}
      override fun onDone(utteranceId: String?) {
        main.post { if (utteranceId == lastId && phase == "speaking") { val d = done; quiet(); d() } }
      }
      @Deprecated("Deprecated in Java")
      override fun onError(utteranceId: String?) = spokenError(utteranceId)
      override fun onError(utteranceId: String?, errorCode: Int) = spokenError(utteranceId)
    })
  }

  private fun spokenError(id: String?) {
    main.post { if (id?.startsWith("$utterance-") == true && phase == "speaking") { quiet(); hint = "Couldn’t play the answer aloud." } }
  }

  /** Speak an answer, then `onDone()`. With no voice for the language it says so once and calls `onDone()` at once. */
  fun speak(text: String, lang: String, onDone: () -> Unit) {
    if (destroyed) return
    quiet()
    val chunks = speechChunks(speechText(text, lang), TextToSpeech.getMaxSpeechInputLength())
    if (chunks.isEmpty()) return onDone()
    phase = "speaking"
    if (ttsOk == null) pending = { say(chunks, lang, onDone) } else say(chunks, lang, onDone)
  }

  private fun say(chunks: List<String>, lang: String, onDone: () -> Unit) {
    if (phase != "speaking") return // interrupted before the voice was ready
    // The Indian English voice may still be downloading: any installed English voice beats silence.
    val ok = ttsOk == true && (listOf(tag(lang)) + if (lang == "en") listOf("en-US", "en-GB") else emptyList()).any {
      tts.setLanguage(Locale.forLanguageTag(it)) >= TextToSpeech.LANG_AVAILABLE && tts.voice?.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
    }
    if (!ok) {
      phase = "idle"
      if (!toldNoVoice) {
        toldNoVoice = true
        hint = if (lang == "ta") "No Tamil voice on this phone, so answers show as text." else "No voice on this phone for spoken answers, so they show as text."
      }
      return onDone()
    }
    if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) { phase = "idle"; return } // in a call: stay quiet
    utterance++
    done = onDone
    lastId = "$utterance-${chunks.lastIndex}"
    chunks.forEachIndexed { i, c -> tts.speak(c, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$utterance-$i") }
  }

  /** Stops whatever is running: recording, speech, a speech waiting for the voice. */
  private fun quiet() {
    if (phase == "listening") rec?.cancel()
    if (phase == "speaking") { tts.stop(); audio.abandonAudioFocusRequest(focus) }
    pending = null; done = {}
    phase = "idle"; level = 0f
  }

  fun destroy() {
    if (destroyed) return
    quiet()
    destroyed = true
    rec?.destroy(); rec = null
    tts.shutdown()
    main.removeCallbacksAndMessages(null)
  }
}

private fun tag(lang: String) = if (lang == "ta") "ta-IN" else "en-IN"

// ---- Text for speech (pure, tested in SpeechTextTest) ----

private val AMOUNT = Regex("""((?<!\w)[-−])?(?:₹|\bRs\.?|\bINR)\s?(\d[\d,]*)(\.\d+)?(?:\s?((?i:crores?|cr|lakhs?|lacs?|l|k))\b)?""")
private val PERCENT = Regex("""((?<!\w)[-−+])?(\d+(?:\.\d+)?)\s?%""")

/** A whole number the Indian way: 123456 → "1 lakh 23 thousand 456" (the voice reads each part). */
internal fun indianWords(n: Long): String {
  if (n < 1000) return n.toString()
  val parts = listOf(n / 10_000_000 to "crore", n / 100_000 % 100 to "lakh", n / 1000 % 100 to "thousand")
    .filter { it.first > 0 }.map { "${it.first} ${it.second}" }
  return (parts + listOfNotNull((n % 1000).takeIf { it > 0 }?.toString())).joinToString(" ")
}

/**
 * Markdown and symbols out, money and percentages in words the voice reads naturally.
 * lang "ta" keeps digits (the Tamil voice reads them) with Tamil unit words.
 */
fun speechText(text: String, lang: String = "en"): String {
  val ta = lang == "ta"
  val lines = text.replace("\r", "").lines().mapNotNull { raw ->
    var l = raw.trim()
    if (l.startsWith("```") || Regex("""^\|?\s*:?-{3,}""").containsMatchIn(l)) return@mapNotNull null // fences, table rules
    l = l.replace(Regex("""^#{1,6}\s*"""), "").replace(Regex("""^>\s*"""), "")
      .replace(Regex("""^(?:[-*•+]|\d{1,2}[.)])\s+"""), "") // bullets, numbered items
      .replace(Regex("""!?\[([^\]]*)]\([^)]*\)"""), "$1") // links, images
      .replace(Regex("""(\*\*|__)(.+?)\1"""), "$2").replace(Regex("""(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?!\w)"""), "$1")
      .replace(Regex("""(?<!\w)_(.+?)_(?!\w)"""), "$1").replace("`", "").replace("~~", "")
      .trim('|').replace(Regex("""\s*\|\s*"""), ", ")
      .trim()
    if (l.isEmpty()) null else if (l.last() in ".!?:;,।") l else "$l." // a pause after each item
  }
  return lines.joinToString(" ")
    .replace(AMOUNT) { m ->
      val (sign, whole, fraction, unit) = m.destructured
      val minus = if (sign.isNotEmpty()) (if (ta) "கழித்தல் " else "minus ") else ""
      val digits = whole.replace(",", "")
      val u = unit.lowercase()
      val unitWord = when {
        u.startsWith("cr") -> if (ta) "கோடி" else "crore"
        u.startsWith("la") || u == "l" -> if (ta) "லட்சம்" else "lakh"
        u == "k" -> if (ta) "ஆயிரம்" else "thousand"
        else -> null
      }
      if (ta) return@replace "$minus$digits${if (unitWord != null) "$fraction $unitWord" else fraction} ரூபாய்"
      if (unitWord != null) return@replace "$minus$digits$fraction $unitWord rupees"
      val n = digits.toLongOrNull() ?: return@replace m.value
      val paise = fraction.drop(1).take(2).padEnd(2, '0').toIntOrNull()?.takeIf { fraction.isNotEmpty() && it > 0 }
      "$minus${indianWords(n)} ${if (n == 1L) "rupee" else "rupees"}${if (paise != null) " $paise paise" else ""}"
    }
    .replace(PERCENT) { m ->
      val (sign, num) = m.destructured
      val s = when (sign) { "" -> ""; "+" -> if (ta) "கூட்டல் " else "plus "; else -> if (ta) "கழித்தல் " else "minus " }
      "$s$num ${if (ta) "சதவீதம்" else "percent"}"
    }
    .replace("→", if (ta) " " else " to ").replace("&", if (ta) " மற்றும் " else " and ")
    .replace(Regex("""[\p{So}\p{Cs}‍️]"""), "") // emoji
    .replace(Regex("""\s+"""), " ").replace(Regex("""\s+([.,!?])"""), "$1").trim()
}

/** Splits at sentence ends so each piece fits `max` characters (TextToSpeech.getMaxSpeechInputLength). */
fun speechChunks(text: String, max: Int): List<String> {
  val out = mutableListOf<String>()
  var cur = StringBuilder()
  fun flush() { if (cur.isNotBlank()) out += cur.toString().trim(); cur = StringBuilder() }
  for (sentence in text.split(Regex("""(?<=[.!?।])\s+"""))) {
    var s = sentence.trim()
    if (s.isEmpty()) continue
    if (cur.isNotEmpty() && cur.length + 1 + s.length > max) flush()
    while (s.length > max) { // one sentence too long: break at the last space that fits
      flush()
      val cut = s.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
      out += s.substring(0, cut).trim()
      s = s.substring(cut).trim()
    }
    if (cur.isNotEmpty()) cur.append(' ')
    cur.append(s)
  }
  flush()
  return out
}
