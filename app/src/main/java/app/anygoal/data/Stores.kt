package app.anygoal.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.anygoal.model.Mirror
import app.anygoal.model.MirrorTask
import app.anygoal.model.TaskStatus
import app.anygoal.model.Vault
import app.anygoal.model.activeGoals
import java.time.LocalDate
import java.io.File

const val VAULT_FILE = "anygoal-vault.json"

class StorageException(message: String) : Exception(message)

interface VaultStore {
    fun read(): String?
    fun write(text: String)
    fun writeBackup(name: String, text: String): String
    fun delete()
}

/** Keeps the folder permission after the picker returns (Storage Access Framework). */
fun takeTree(ctx: Context, uri: Uri) {
    try {
        ctx.contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    } catch (_: SecurityException) {
    }
}

/** Used only if the user skips the folder. This file is deleted when the app is uninstalled. */
class PrivateStore(ctx: Context) : VaultStore {
    private val file = File(ctx.filesDir, VAULT_FILE)
    override fun read(): String? = if (file.exists()) file.readText(Charsets.UTF_8) else null
    override fun write(text: String) {
        val tmp = File(file.parentFile, "$VAULT_FILE.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }
    override fun writeBackup(name: String, text: String): String =
        throw StorageException("Choose a folder first, so backups can be saved outside the app.")
    override fun delete() {
        file.delete()
    }
}

/** The user's chosen folder (document-tree URI). Files here survive uninstall. */
class FolderStore(private val ctx: Context, private val tree: Uri) : VaultStore {
    private fun dir(): DocumentFile {
        val granted = ctx.contentResolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }
        if (!granted) throw StorageException("Any Goal no longer has access to your folder. Please choose it again.")
        val d = DocumentFile.fromTreeUri(ctx, tree)
        if (d == null || !d.exists() || !d.canWrite()) {
            throw StorageException("The folder is missing or cannot be written. Please choose it again.")
        }
        return d
    }

    private fun writeTo(file: DocumentFile, text: String) {
        val out = ctx.contentResolver.openOutputStream(file.uri, "wt")
            ?: throw StorageException("Could not open the file for writing.")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    override fun read(): String? {
        val f = dir().findFile(VAULT_FILE) ?: return null
        val input = ctx.contentResolver.openInputStream(f.uri) ?: throw StorageException("Could not read the vault file.")
        return input.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    override fun write(text: String) {
        val d = dir()
        val f = d.findFile(VAULT_FILE) ?: d.createFile("application/json", VAULT_FILE)
            ?: throw StorageException("Could not create the vault file in that folder.")
        writeTo(f, text)
    }

    override fun writeBackup(name: String, text: String): String {
        val f = dir().createFile("application/json", name)
            ?: throw StorageException("Could not create the backup file in that folder.")
        writeTo(f, text)
        return f.name ?: name
    }

    override fun delete() {
        dir().findFile(VAULT_FILE)?.delete()
    }
}

/** Schedule-only copy (no goal text) in app-private storage so reminders can run without opening the vault. */
object MirrorStore {
    const val PREFS = "anygoal_prefs"
    private const val KEY = "mirror"

    fun read(ctx: Context): Mirror? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let {
            try {
                VaultCodec.json.decodeFromString(Mirror.serializer(), it)
            } catch (e: Exception) {
                null
            }
        }

    fun write(ctx: Context, m: Mirror) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, VaultCodec.json.encodeToString(Mirror.serializer(), m)).apply()
    }

    fun update(ctx: Context, v: Vault) {
        val old = read(ctx)
        val from = LocalDate.now().minusDays(1).toString()
        val active = v.activeGoals().map { it.id }.toSet()
        val tasks = v.tasks.filter { it.goalId in active && it.status != TaskStatus.DONE && it.date >= from }
            .map { MirrorTask(it.id, it.date, it.slot, it.snoozeUntil, it.status == TaskStatus.STARTED) }
        write(ctx, Mirror(settings = v.settings, state = v.state, tasks = tasks, lastReminderAt = old?.lastReminderAt ?: 0))
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
