package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      ApiEndpointEntity::class,
      CronJobEntity::class,
      ExecutionLogEntity::class,
      LocalModelEntity::class,
      OllamaServerEntity::class,
      ChatMessageEntity::class,
    ],
  version = 1,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun apiEndpointDao(): ApiEndpointDao

  abstract fun cronJobDao(): CronJobDao

  abstract fun executionLogDao(): ExecutionLogDao

  abstract fun localModelDao(): LocalModelDao

  abstract fun ollamaServerDao(): OllamaServerDao

  abstract fun chatMessageDao(): ChatMessageDao

  companion object {
    @Volatile private var INSTANCE: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "datamind_local.db",
              )
              .fallbackToDestructiveMigration(true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
