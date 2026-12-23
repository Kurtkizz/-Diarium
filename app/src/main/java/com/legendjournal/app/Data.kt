package com.legendjournal.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

@Entity data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: String, val minute: Int, val text: String)
@Entity data class Page(@PrimaryKey val date: String, val text: String)

@Dao interface JournalDao {
    @Query("SELECT * FROM Entry WHERE date = :date ORDER BY minute, id") fun entries(date: String): Flow<List<Entry>>
    @Query("SELECT text FROM Page WHERE date = :date") fun page(date: String): String?
    @Query("SELECT * FROM Entry") fun allEntries(): List<Entry>
    @Query("SELECT * FROM Page") fun allPages(): List<Page>
    @Upsert fun save(entry: Entry)
    @Upsert fun save(page: Page)
    @Delete fun delete(entry: Entry)
}

// When the tables change: raise version and ADD a migration here. Never use destructive migration.
val MIGRATIONS = arrayOf<Migration>()

@Database(entities = [Entry::class, Page::class], version = 1, exportSchema = false)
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
