package com.legendjournal.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: String, val minute: Int, val text: String)
@Entity data class Page(@PrimaryKey val date: String, val text: String)

@Entity data class Setting(@PrimaryKey val name: String, val content: String)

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
    @Delete fun delete(entry: Entry)
}

// When the tables change: raise version and ADD a migration here. Never use destructive migration.
val MIGRATIONS = arrayOf<Migration>(
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `Setting` (`name` TEXT NOT NULL, `content` TEXT NOT NULL, PRIMARY KEY(`name`))")
        }
    }
)

@Database(entities = [Entry::class, Page::class, Setting::class], version = 2, exportSchema = false)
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
