package com.pettagam.app.statement

import android.net.Uri
import com.pettagam.app.App
import com.pettagam.app.ai.Attachment
import com.pettagam.app.ai.Cat
import com.pettagam.app.ai.aiReady
import com.pettagam.app.ai.readAttachment
import com.pettagam.app.ai.textOf
import com.pettagam.app.db.listCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The PDF needs a password, and the remembered ones don't open it. */
class LockedStatement : Exception()

/** Opens a statement on this phone, then reads it. */
suspend fun openStatement(uri: Uri, password: String? = null, onProgress: (ReadProgress) -> Unit = {}): Statement = statementOf(listOf(readAttachment(uri, password)), onProgress)

/** The AI reads the text (see readWithAi), or the HDFC rules when AI is off. Photos and scanned pages are copied into text first, so they go through the same checks. */
suspend fun statementOf(files: List<Attachment>, onProgress: (ReadProgress) -> Unit = {}): Statement = withContext(Dispatchers.IO) {
  if (!aiReady()) return@withContext readStatement(files.joinToString("\n") { it.text ?: throw StatementError("A photo or scanned PDF needs the AI to read it. Turn it on, or download the statement as a PDF from NetBanking.") })
  onProgress(ReadProgress(0, 1, 0))
  readWithAi(textOf(files), listCategories(App.db).map { Cat(it.name, it.kind) }, onProgress)
}
