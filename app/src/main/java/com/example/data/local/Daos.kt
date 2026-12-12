package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ApiEndpointDao {
  @Query("SELECT * FROM api_endpoints ORDER BY createdAt DESC")
  fun observeAll(): Flow<List<ApiEndpointEntity>>

  @Query("SELECT * FROM api_endpoints ORDER BY createdAt DESC")
  suspend fun getAllOnce(): List<ApiEndpointEntity>

  @Query("SELECT * FROM api_endpoints WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): ApiEndpointEntity?

  @Query("SELECT * FROM api_endpoints WHERE LOWER(name) LIKE '%' || LOWER(:name) || '%' LIMIT 1")
  suspend fun findByName(name: String): ApiEndpointEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(endpoint: ApiEndpointEntity): Long

  @Update suspend fun update(endpoint: ApiEndpointEntity)

  @Query("DELETE FROM api_endpoints WHERE id = :id") suspend fun deleteById(id: Long)
}

@Dao
interface CronJobDao {
  @Query("SELECT * FROM cron_jobs ORDER BY createdAt DESC")
  fun observeAll(): Flow<List<CronJobEntity>>

  @Query("SELECT * FROM cron_jobs WHERE isEnabled = 1")
  suspend fun getEnabledJobs(): List<CronJobEntity>

  @Query("SELECT * FROM cron_jobs WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): CronJobEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(job: CronJobEntity): Long

  @Update suspend fun update(job: CronJobEntity)

  @Query("DELETE FROM cron_jobs WHERE id = :id") suspend fun deleteById(id: Long)
}

@Dao
interface ExecutionLogDao {
  @Query("SELECT * FROM execution_logs ORDER BY executedAt DESC LIMIT 100")
  fun observeRecent(): Flow<List<ExecutionLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(log: ExecutionLogEntity): Long

  @Query("DELETE FROM execution_logs") suspend fun clearAll()
}

@Dao
interface LocalModelDao {
  @Query("SELECT * FROM local_models ORDER BY addedAt DESC")
  fun observeAll(): Flow<List<LocalModelEntity>>

  @Query("SELECT * FROM local_models WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): LocalModelEntity?

  @Query("SELECT * FROM local_models WHERE repoId = :repoId AND fileName = :fileName LIMIT 1")
  suspend fun getByRepoAndFile(repoId: String, fileName: String): LocalModelEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(model: LocalModelEntity): Long

  @Update suspend fun update(model: LocalModelEntity)

  @Query("DELETE FROM local_models WHERE id = :id") suspend fun deleteById(id: Long)
}

@Dao
interface OllamaServerDao {
  @Query("SELECT * FROM ollama_servers ORDER BY id ASC")
  fun observeAll(): Flow<List<OllamaServerEntity>>

  @Query("SELECT * FROM ollama_servers WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): OllamaServerEntity?

  @Query("SELECT * FROM ollama_servers ORDER BY id ASC")
  suspend fun getAllOnce(): List<OllamaServerEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(server: OllamaServerEntity): Long

  @Update suspend fun update(server: OllamaServerEntity)

  @Query("DELETE FROM ollama_servers WHERE id = :id") suspend fun deleteById(id: Long)
}

@Dao
interface ChatMessageDao {
  @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
  fun observeAll(): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC, id DESC LIMIT :limit")
  suspend fun getRecentMessages(limit: Int): List<ChatMessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(message: ChatMessageEntity): Long

  @Update suspend fun update(message: ChatMessageEntity)

  @Query("DELETE FROM chat_messages") suspend fun clearAll()
}
