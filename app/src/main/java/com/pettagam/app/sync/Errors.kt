package com.pettagam.app.sync

// Sync errors in plain words.

/** No internet, as the phone reports it (fetch, DNS, socket and timeout errors). */
private val OFFLINE_RE = Regex(
  "network|fetch failed|failed to fetch|unknownhost|unable to resolve host|no address associated|timed? ?out|timeout|econn|enotfound|socket|connection (?:refused|reset|abort)|internet",
  RegexOption.IGNORE_CASE,
)

data class DescribeSyncError(val offline: Boolean, val message: String?)

/**
 * A backup error, in words for people. Offline isn't an error (edits wait on the phone), so it gets
 * no message. Everything else becomes one plain sentence; the raw text never reaches the screen.
 */
fun describeSyncError(raw: String): DescribeSyncError {
  if (OFFLINE_RE.containsMatchIn(raw)) return DescribeSyncError(true, null)
  // Google Play services' DEVELOPER_ERROR: no Android OAuth client for this package + signing key.
  if (Regex("DEVELOPER_ERROR").containsMatchIn(raw))
    return DescribeSyncError(false, "Google sign-in isn’t set up for this build: this build’s package + SHA-1 isn’t registered in Google Cloud.")
  if (Regex("VAULT_LOCKED").containsMatchIn(raw)) return DescribeSyncError(false, "Your Drive backup is encrypted. Enter the sync password in Backup to keep syncing.")
  if (Regex("storageQuotaExceeded|quota", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return DescribeSyncError(false, "Your Google Drive is full. Free up space to keep backing up.")
  if (Regex("\\b401\\b|sign.?in|SIGN_IN_REQUIRED|invalid_grant|token", RegexOption.IGNORE_CASE).containsMatchIn(raw))
    return DescribeSyncError(false, "Google needs you to sign in again. Reconnect Google Drive in Backup.")
  if (Regex("\\b403\\b|insufficient|scope", RegexOption.IGNORE_CASE).containsMatchIn(raw))
    return DescribeSyncError(false, "Pettagam no longer has access to Drive. Reconnect Google Drive in Backup.")
  return DescribeSyncError(false, "Couldn’t reach Google Drive right now. Your data is safe on this phone; we’ll try again.")
}
