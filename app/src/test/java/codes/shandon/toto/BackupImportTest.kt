package codes.shandon.toto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class BackupImportTest {
    private val accounts = listOf(
        Account(issuer = "Google", username = "you@gmail.com", secret = "JBSWY3DPEHPK3PXP"),
        Account(issuer = "GitHub", username = "", secret = "KRSXG5CTMVRXEZLU")
    )

    private fun lastPassAccount(
        issuer: String = "Google",
        user: String = "you@gmail.com",
        secret: String = "JBSWY3DPEHPK3PXP",
        algorithm: String = "SHA1",
        digits: Int = 6,
        timeStep: Int = 30,
        originalIssuer: String = issuer
    ) = """
        {
          "accountID": "8f1c2e9a-0000-4000-8000-000000000001",
          "lmiUserId": "",
          "issuerName": "$issuer",
          "originalIssuerName": "$originalIssuer",
          "userName": "$user",
          "originalUserName": "$user",
          "pushNotification": false,
          "secret": "$secret",
          "timeStep": $timeStep,
          "digits": $digits,
          "creationTimestamp": 1700000000000,
          "isFavorite": false,
          "algorithm": "$algorithm",
          "folderData": { "folderId": 0, "position": 0 }
        }
    """

    private fun lastPassExport(vararg accounts: String) = """
        {
          "deviceId": "3d0d4c0e-0000-4000-8000-000000000000",
          "deviceSecret": "x",
          "localDeviceId": "3d0d4c0e-0000-4000-8000-000000000001",
          "deviceName": "Pixel",
          "version": 3,
          "accounts": [${accounts.joinToString(",")}],
          "folders": [
            { "id": 0, "name": "Favorites", "isOpened": true },
            { "id": 1, "name": "Other Accounts", "isOpened": true }
          ],
          "backupInfo": {
            "creationDate": "2026-11-19T10:00:00.000",
            "deviceOS": "android",
            "appVersion": "4.0.0"
          }
        }
    """

    @Test
    fun totoEncryptedBackupStillWorks() {
        val backup = BackupCrypto.encrypt(accounts, "correct horse".toCharArray())
        assertTrue(BackupImport.needsPassword(backup))
        assertEquals(ImportedBackup(accounts), BackupImport.read(backup, "correct horse".toCharArray()))
    }

    @Test(expected = AEADBadTagException::class)
    fun totoWrongPasswordStillFails() {
        val backup = BackupCrypto.encrypt(accounts, "correct horse".toCharArray())
        BackupImport.read(backup, "wrong horse".toCharArray())
    }

    @Test
    fun totoUnencryptedBackupStillWorks() {
        val backup = BackupCrypto.encrypt(accounts, null)
        assertFalse(BackupImport.needsPassword(backup))
        assertEquals(ImportedBackup(accounts), BackupImport.read(backup, null))
    }

    @Test
    fun lastPassExportIsDetectedAndRead() {
        val export = lastPassExport(
            lastPassAccount(),
            lastPassAccount(issuer = "GitHub", user = "", secret = "KRSXG5CTMVRXEZLU")
        )
        assertFalse(BackupImport.needsPassword(export))
        assertEquals(ImportedBackup(accounts), BackupImport.read(export, null))
    }

    @Test
    fun lastPassUnsupportedAccountsAreSkipped() {
        val export = lastPassExport(
            lastPassAccount(),
            lastPassAccount(secret = "GEZDGNBVGY3TQOJQ", algorithm = "SHA256"),
            lastPassAccount(secret = "GEZDGNBVGY3TQOJR", digits = 8),
            lastPassAccount(secret = "GEZDGNBVGY3TQOJS", timeStep = 60),
            lastPassAccount(secret = "not base32!")
        )
        val result = BackupImport.read(export, null)
        assertEquals(listOf(accounts[0]), result.accounts)
        assertEquals(4, result.skipped)
    }

    @Test
    fun lastPassSecretIsNormalized() {
        val result = BackupImport.read(lastPassExport(lastPassAccount(secret = "jbsw y3dp ehpk 3pxp")), null)
        assertEquals("JBSWY3DPEHPK3PXP", result.accounts.single().secret)
    }

    @Test
    fun lastPassBlankIssuerFallsBack() {
        val original = BackupImport.read(
            lastPassExport(lastPassAccount(issuer = "", originalIssuer = "Dropbox")), null
        )
        assertEquals("Dropbox", original.accounts.single().issuer)

        val user = BackupImport.read(
            lastPassExport(lastPassAccount(issuer = "", originalIssuer = "", user = "me@x.com")), null
        )
        assertEquals("me@x.com", user.accounts.single().issuer)
    }

    @Test
    fun lastPassEmptyExport() {
        assertEquals(ImportedBackup(emptyList()), BackupImport.read(lastPassExport(), null))
    }

    @Test(expected = InvalidBackupException::class)
    fun rejectsUnknownJson() {
        BackupImport.needsPassword("""{"accounts": [{"secret": "JBSWY3DPEHPK3PXP"}]}""")
    }

    @Test(expected = InvalidBackupException::class)
    fun rejectsGarbage() {
        BackupImport.read("not json at all", null)
    }
}
