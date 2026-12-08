package app.margin.index

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.margin.core.FileStamp
import app.margin.core.IndexStore
import app.margin.core.IndexedFile

/**
 * Margin's database: one table with a copy of each note file, in Margin's private
 * storage (`databases/index.db`). Search adds its word index here.
 */
class SqliteIndexStore(context: Context) : SQLiteOpenHelper(context, NAME, null, VERSION), IndexStore {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE notes (path TEXT PRIMARY KEY, modified INTEGER NOT NULL, size INTEGER NOT NULL, fingerprint TEXT NOT NULL, text TEXT NOT NULL)")
    }

    /** Only a copy of the files: a new layout starts empty, and the next rescan fills it again. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS notes")
        onCreate(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = onUpgrade(db, oldVersion, newVersion)

    override fun files(): List<IndexedFile> =
        readableDatabase.query("notes", arrayOf("path", "modified", "size", "fingerprint"), null, null, null, null, null).use { c ->
            buildList { while (c.moveToNext()) add(IndexedFile(c.getString(0), FileStamp(c.getLong(1), c.getLong(2)), c.getString(3))) }
        }

    override fun put(file: IndexedFile, text: String) {
        val row = ContentValues().also {
            it.put("path", file.path)
            it.put("modified", file.stamp.modified)
            it.put("size", file.stamp.size)
            it.put("fingerprint", file.fingerprint)
            it.put("text", text)
        }
        writableDatabase.insertWithOnConflict("notes", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun touch(path: String, stamp: FileStamp) {
        val row = ContentValues().also {
            it.put("modified", stamp.modified)
            it.put("size", stamp.size)
        }
        writableDatabase.update("notes", row, "path = ?", arrayOf(path))
    }

    override fun remove(path: String) {
        writableDatabase.delete("notes", "path = ?", arrayOf(path))
    }

    override fun texts(): Map<String, String> =
        readableDatabase.query("notes", arrayOf("path", "text"), null, null, null, null, null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }

    companion object {
        const val NAME = "index.db"
        const val VERSION = 1
    }
}
