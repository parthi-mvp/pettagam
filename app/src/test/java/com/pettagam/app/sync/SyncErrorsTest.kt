package com.pettagam.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncErrorsTest {
  @Test fun describeSyncErrorOfflineIsQuietEverythingElseIsOnePlainSentence() {
    val android = "fetch failed: java.net.UnknownHostException: Unable to resolve host \"www.googleapis.com\": No address associated"
    assertEquals(DescribeSyncError(true, null), describeSyncError(android))
    assertEquals(true, describeSyncError("Network request failed").offline)
    val full = describeSyncError("Google Drive 403: {\"error\":{\"errors\":[{\"reason\":\"storageQuotaExceeded\"}]}}")
    assertTrue(Regex("Drive is full").containsMatchIn(full.message ?: ""))
    assertFalse("no raw detail on screen", Regex("403|reason").containsMatchIn(full.message ?: ""))
    assertTrue(Regex("sign in again").containsMatchIn(describeSyncError("Google Drive 401: Invalid Credentials").message ?: ""))
    assertTrue(Regex("Reconnect").containsMatchIn(describeSyncError("SIGN_IN_REQUIRED").message ?: ""))
    assertTrue(Regex("sync password").containsMatchIn(describeSyncError("VAULT_LOCKED").message ?: ""))
    assertNotNull(describeSyncError("Something odd").message)
  }
}
