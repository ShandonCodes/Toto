package codes.shandon.toto

import org.json.JSONObject

// Accounts read from a backup, plus how many entries were left out because we can't generate
// their codes (non-SHA1, 8 digits, 60s...) or they were malformed
data class ImportedBackup(val accounts: List<Account>, val skipped: Int = 0)

// Single entry point for "import codes": works out which app wrote the file and hands it to the
// matching reader, so the user never has to say where a backup came from.
object BackupImport {

    private sealed interface Source {
        data object Toto : Source
        data class LastPass(val root: JSONObject) : Source
    }

    // Throws InvalidBackupException for files no reader recognises
    fun needsPassword(contents: String): Boolean = when (detect(contents)) {
        Source.Toto -> BackupCrypto.isEncrypted(contents)
        is Source.LastPass -> false
    }

    // [password] is only used for encrypted Toto backups. Throws InvalidBackupException for
    // unrecognised files, and javax.crypto.AEADBadTagException for a wrong password.
    fun read(contents: String, password: CharArray?): ImportedBackup = when (val source = detect(contents)) {
        Source.Toto -> ImportedBackup(BackupCrypto.decrypt(contents, password))
        is Source.LastPass -> LastPassImport.read(source.root)
    }

    private fun detect(contents: String): Source {
        val root = try {
            JSONObject(contents)
        } catch (e: Exception) {
            throw InvalidBackupException("Not JSON")
        }
        return when {
            BackupCrypto.isOurFormat(root) -> Source.Toto
            LastPassImport.matches(root) -> Source.LastPass(root)
            else -> throw InvalidBackupException("Unknown format")
        }
    }
}
