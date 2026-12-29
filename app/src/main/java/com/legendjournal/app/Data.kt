package com.legendjournal.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index("date")]) data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: String, val minute: Int, val text: String)
@Entity data class Page(@PrimaryKey val date: String, val text: String)

@Entity data class Setting(@PrimaryKey val name: String, val content: String)

data class DayCount(val date: String, val n: Int)
data class Hit(val date: String, val text: String)

@Dao interface JournalDao {
    @Query("SELECT * FROM Entry WHERE date = :date ORDER BY minute, id") fun entries(date: String): Flow<List<Entry>>
    @Query("SELECT text FROM Page WHERE date = :date") fun page(date: String): String?
    @Query("SELECT * FROM Entry") fun allEntries(): List<Entry>
    @Query("SELECT * FROM Page") fun allPages(): List<Page>
    @Upsert fun save(entry: Entry)
    @Upsert fun save(page: Page)
    @Query("SELECT content FROM Setting WHERE name = :name") fun setting(name: String): String?
    @Query("SELECT * FROM Setting") fun allSettings(): List<Setting>
    @Upsert fun save(setting: Setting)
    @Query("""SELECT date, COUNT(*) AS n FROM (
        SELECT date FROM Entry WHERE date BETWEEN :from AND :to
        UNION ALL SELECT date FROM Page WHERE text != '' AND date BETWEEN :from AND :to
        UNION ALL SELECT substr(name, instr(name, '_') + 1, 10) AS date FROM Setting
            WHERE content != '' AND content != '0'
            AND (name GLOB 'a_20*' OR name GLOB 'r_20*' OR name GLOB 'g[123]_20*' OR name GLOB 'task[123]_20*' OR name GLOB 'done_20*' OR name GLOB 'mood_20*' OR name GLOB 'photo_20*')
    ) WHERE date BETWEEN :from AND :to GROUP BY date ORDER BY date DESC""")
    fun logged(from: String, to: String): List<DayCount>

    @Query("SELECT * FROM Setting WHERE name GLOB 'done_20*' AND substr(name, 6, 10) BETWEEN :from AND :to")
    fun done(from: String, to: String): List<Setting>

    @Query("SELECT substr(name, 4, 10) AS date, content AS text FROM Setting WHERE name GLOB 'g[123]_20*' AND content != '' AND substr(name, 4, 10) BETWEEN :from AND :to ORDER BY date DESC LIMIT 20")
    fun gratitudes(from: String, to: String): List<Hit>

    @Query("""SELECT date, text FROM Entry WHERE instr(lower(text), lower(:word)) > 0 AND date BETWEEN :from AND :to
        UNION ALL SELECT date, text FROM Page WHERE instr(lower(text), lower(:word)) > 0 AND date BETWEEN :from AND :to
        UNION ALL SELECT substr(name, instr(name, '_') + 1, 10) AS date, content AS text FROM Setting
            WHERE (name GLOB 'a_20*' OR name GLOB 'r_20*' OR name GLOB 'g[123]_20*' OR name GLOB 'task[123]_20*')
            AND instr(lower(content), lower(:word)) > 0 AND substr(name, instr(name, '_') + 1, 10) BETWEEN :from AND :to
        ORDER BY date DESC""")
    fun search(word: String, from: String, to: String): List<Hit>

    @Query("SELECT * FROM Entry WHERE date = :date ORDER BY minute, id") fun entriesNow(date: String): List<Entry>

    @Query("SELECT * FROM Setting WHERE name GLOB :pattern AND content != '' ORDER BY name")
    fun matching(pattern: String): List<Setting>
    @Delete fun delete(entry: Entry)
}

// When the tables change: raise version and ADD a migration here. Never use destructive migration.
val MIGRATIONS = arrayOf<Migration>(
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `Setting` (`name` TEXT NOT NULL, `content` TEXT NOT NULL, PRIMARY KEY(`name`))")
        }
    },
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_Entry_date` ON `Entry` (`date`)")
        }
    }
)

@Database(entities = [Entry::class, Page::class, Setting::class], version = 3, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): JournalDao
    companion object {
        @Volatile private var instance: Db? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, Db::class.java, "legend.db")
                .addMigrations(*MIGRATIONS).build().also { instance = it }
        }
    }
}
