package app.anygoal.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.anygoal.data.VaultCodec.VaultKey
import app.anygoal.model.Vault
import app.anygoal.notify.ReminderScheduler
import app.anygoal.notify.WatcherService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed interface LoadResult {
    object Empty : LoadResult
    data class Loaded(val vault: Vault) : LoadResult
    object NeedsPassphrase : LoadResult
    data class Failed(val message: String) : LoadResult
}

sealed interface Restore {
    data class Ok(val vault: Vault) : Restore
    object NeedsPassphrase : Restore
    data class Error(val message: String) : Restore
}

class VaultRepository(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences(MirrorStore.PREFS, Context.MODE_PRIVATE)
    private val lock = Mutex()

    @Volatile private var key: VaultKey? = null

    val treeUri: Uri? get() = prefs.getString("tree_uri", null)?.let { Uri.parse(it) }
    val encrypted: Boolean get() = prefs.getBoolean("encrypted", false)

    fun folderLabel(): String? = treeUri?.let {
        try {
            DocumentFile.fromTreeUri(ctx, it)?.name ?: it.lastPathSegment
        } catch (e: Exception) {
            it.lastPathSegment
        }
    }

    private fun store(): VaultStore = treeUri?.let { FolderStore(ctx, it) } ?: PrivateStore(ctx)

    private fun msg(e: Exception): String = when (e) {
        is StorageException -> e.message ?: "Storage problem."
        is VaultCodec.VaultException -> e.message ?: "The vault file is not valid."
        else -> "Something went wrong. Please try again."
    }

    private fun setPrefs(folder: Uri?, enc: Boolean) {
        val e = prefs.edit()
        if (folder == null) e.remove("tree_uri") else e.putString("tree_uri", folder.toString())
        e.putBoolean("encrypted", enc)
        e.commit()
    }

    private fun encode(v: Vault): String {
        val stamped = v.copy(meta = v.meta.copy(updatedAt = System.currentTimeMillis(), storageMode = if (encrypted) "encrypted" else "standard"))
        return if (encrypted) {
            VaultCodec.encodeEncrypted(stamped, key ?: throw VaultCodec.VaultException("The vault is locked."))
        } else {
            VaultCodec.encodeStandard(stamped)
        }
    }

    private fun writeLocked(v: Vault) {
        store().write(encode(v))
        MirrorStore.update(ctx, v)
        ReminderScheduler.schedule(ctx)
    }

    suspend fun load(): LoadResult = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val text = store().read() ?: return@withLock LoadResult.Empty
                if (VaultCodec.isEncrypted(text)) {
                    val k = key ?: return@withLock LoadResult.NeedsPassphrase
                    LoadResult.Loaded(VaultCodec.decryptWithKey(text, k))
                } else {
                    LoadResult.Loaded(VaultCodec.decode(text, null))
                }
            } catch (e: Exception) {
                LoadResult.Failed(msg(e))
            }
        }
    }

    suspend fun create(v: Vault, folder: Uri?, pass: CharArray?) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (folder != null && FolderStore(ctx, folder).read() != null) {
                throw StorageException(
                    "That folder already has an Any Goal vault. Use \"Restore existing data\", or choose another folder.",
                )
            }
            setPrefs(folder, pass != null)
            key = pass?.let { VaultCodec.deriveKey(it) }
            writeLocked(v)
        }
    }

    suspend fun save(v: Vault) = withContext(Dispatchers.IO) { lock.withLock { writeLocked(v) } }

    private fun open(text: String, pass: CharArray?): Pair<Vault, VaultKey?>? {
        if (VaultCodec.isEncrypted(text)) {
            if (pass == null) return null
            val (v, k) = VaultCodec.decodeEncrypted(text, pass)
            return v to k
        }
        return VaultCodec.decode(text, null) to null
    }

    suspend fun restoreFrom(folder: Uri, pass: CharArray?): Restore = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val text = FolderStore(ctx, folder).read()
                    ?: return@withLock Restore.Error("No $VAULT_FILE was found in that folder. Choose the folder you used before.")
                val (v, k) = open(text, pass) ?: return@withLock Restore.NeedsPassphrase
                setPrefs(folder, k != null)
                key = k
                MirrorStore.update(ctx, v)
                ReminderScheduler.schedule(ctx)
                Restore.Ok(v)
            } catch (e: Exception) {
                Restore.Error(msg(e))
            }
        }
    }

    suspend fun importFile(uri: Uri, pass: CharArray?): Restore = withContext(Dispatchers.IO) {
        try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Restore.Error("Could not read that file.")
            if (bytes.size > 20_000_000) return@withContext Restore.Error("That file is too large to be an Any Goal backup.")
            val (v, _) = open(bytes.toString(Charsets.UTF_8), pass) ?: return@withContext Restore.NeedsPassphrase
            Restore.Ok(v)
        } catch (e: Exception) {
            Restore.Error(msg(e))
        }
    }

    suspend fun unlock(pass: CharArray): Restore = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val text = store().read() ?: return@withLock Restore.Error("No vault file was found.")
                val (v, k) = VaultCodec.decodeEncrypted(text, pass)
                key = k
                Restore.Ok(v)
            } catch (e: Exception) {
                Restore.Error(msg(e))
            }
        }
    }

    suspend fun exportBackup(v: Vault): String = withContext(Dispatchers.IO) {
        lock.withLock {
            if (treeUri == null) throw StorageException("Choose a folder first, so backups can be saved outside the app.")
            store().writeBackup("anygoal-backup-${LocalDate.now()}.json", encode(v))
        }
    }

    suspend fun changeFolder(v: Vault, folder: Uri) = withContext(Dispatchers.IO) {
        lock.withLock {
            setPrefs(folder, encrypted)
            writeLocked(v)
        }
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                store().delete()
            } catch (_: Exception) {
            }
            forgetLocked()
        }
    }

    suspend fun forget() = withContext(Dispatchers.IO) { lock.withLock { forgetLocked() } }

    private fun forgetLocked() {
        treeUri?.let {
            try {
                ctx.contentResolver.releasePersistableUriPermission(
                    it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
        }
        prefs.edit().clear().commit()
        key = null
        ReminderScheduler.cancel(ctx)
        WatcherService.sync(ctx, false)
    }
}
