package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.CallRecord
import com.example.security.SecurityManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [CallRecord::class], version = 2, exportSchema = false)
abstract class CallDatabase : RoomDatabase() {
    abstract fun callDao(): CallDao

    companion object {
        @Volatile
        private var INSTANCE: CallDatabase? = null

        @Volatile
        var isSqlCipherActive: Boolean = false
            private set

        fun getDatabase(context: Context): CallDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val builder = Room.databaseBuilder(
                    appContext,
                    CallDatabase::class.java,
                    "callgeo_sqlcipher_v2.db"
                ).fallbackToDestructiveMigration()

                try {
                    System.loadLibrary("sqlcipher")
                    val passphrase = SecurityManager.getDatabasePassphrase(appContext)
                    val factory = SupportOpenHelperFactory(passphrase)
                    builder.openHelperFactory(factory)
                    isSqlCipherActive = true
                } catch (t: Throwable) {
                    Log.w("CallDatabase", "SQLCipher native load fallback (e.g. Robolectric JVM): ${t.message}")
                    isSqlCipherActive = false
                }

                val instance = builder.build()
                INSTANCE = instance
                instance
            }
        }
    }
}
