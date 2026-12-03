package codes.shandon.toto

import org.json.JSONObject

// Reads the unencrypted JSON file LastPass Authenticator exports:
// { "deviceId": ..., "version": 3, "accounts": [{ "issuerName", "userName", "secret",
//   "algorithm", "digits", "timeStep", ... }], "folders": [...], "backupInfo": {...} }
// Folders, favourites and push-notification accounts have no equivalent here and are ignored.
object LastPassImport {

    // Cheap shape check used to pick a parser; doesn't validate individual accounts
    fun matches(root: JSONObject): Boolean {
        val accounts = root.optJSONArray("accounts") ?: return false
        if (!root.has("deviceId") && !root.has("backupInfo")) return false
        val first = accounts.optJSONObject(0) ?: return accounts.length() == 0
        return first.has("secret") && (first.has("issuerName") || first.has("accountID"))
    }

    fun read(root: JSONObject): ImportedBackup {
        val array = root.optJSONArray("accounts") ?: throw InvalidBackupException("No accounts")
        val accounts = mutableListOf<Account>()
        var skipped = 0
        for (i in 0 until array.length()) {
            val account = array.optJSONObject(i)?.let(::toAccount)
            if (account != null) accounts += account else skipped++
        }
        return ImportedBackup(accounts, skipped)
    }

    // Null for entries we can't produce correct codes for
    private fun toAccount(item: JSONObject): Account? {
        // We only generate SHA1 / 6 digits / 30 seconds; missing fields mean the defaults
        val algorithm = item.optString("algorithm").ifBlank { "SHA1" }
        if (!algorithm.equals("SHA1", ignoreCase = true)) return null
        if (item.optInt("digits", 6) != 6) return null
        if (item.optInt("timeStep", 30) != 30) return null

        val secret = OtpAuth.normalizeSecret(item.optString("secret"))
        if (secret.isEmpty() || OtpAuth.secretProblem(secret) == OtpAuth.SecretProblem.BAD_CHARACTERS) {
            return null
        }

        val username = item.optString("userName").trim()
        val issuer = item.optString("issuerName").trim()
            .ifEmpty { item.optString("originalIssuerName").trim() }
            .ifEmpty { username }
            .ifEmpty { return null }
        return Account(issuer = issuer, username = username, secret = secret)
    }
}
