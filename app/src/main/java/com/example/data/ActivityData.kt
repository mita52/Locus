package com.example.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

enum class ActivityCategory {
  FILE_OPS,
  EDIT,
  COLLECTION,
  STORAGE,
}

enum class ActivityActionType(val category: ActivityCategory) {
  CREATE_FILE(ActivityCategory.FILE_OPS),
  CREATE_FOLDER(ActivityCategory.FILE_OPS),
  RENAME(ActivityCategory.FILE_OPS),
  MOVE(ActivityCategory.FILE_OPS),
  COPY(ActivityCategory.FILE_OPS),
  MOVE_TO_TRASH(ActivityCategory.FILE_OPS),
  RESTORE_FROM_TRASH(ActivityCategory.FILE_OPS),
  DELETE_PERMANENTLY(ActivityCategory.FILE_OPS),
  COMPRESS_ARCHIVE(ActivityCategory.FILE_OPS),
  EXTRACT_ARCHIVE(ActivityCategory.FILE_OPS),
  CONVERT_FILE(ActivityCategory.FILE_OPS),
  EDIT_IMAGE(ActivityCategory.EDIT),
  EDIT_VIDEO(ActivityCategory.EDIT),
  EDIT_TEXT(ActivityCategory.EDIT),
  COLLECTION_CREATED(ActivityCategory.COLLECTION),
  COLLECTION_DELETED(ActivityCategory.COLLECTION),
  COLLECTION_PINNED(ActivityCategory.COLLECTION),
  COLLECTION_UNPINNED(ActivityCategory.COLLECTION),
  COLLECTION_ITEM_ADDED(ActivityCategory.COLLECTION),
  COLLECTION_ITEM_REMOVED(ActivityCategory.COLLECTION),
  STORAGE_CONNECTED(ActivityCategory.STORAGE);

  companion object {
    fun fromStored(name: String): ActivityActionType =
      entries.firstOrNull { it.name == name } ?: CREATE_FILE
  }
}

data class ActivityLogEntry(
  val id: String,
  val actionType: ActivityActionType,
  val title: String,
  val detail: String = "",
  val timestampMillis: Long,
)

@Entity(
  tableName = "activity_logs",
  indices = [Index(value = ["timestampMillis"])],
)
data class ActivityLogEntity(
  @PrimaryKey val id: String,
  val actionType: String,
  val category: String,
  val title: String,
  val detail: String,
  val timestampMillis: Long,
) {
  fun toDomain(): ActivityLogEntry =
    ActivityLogEntry(
      id = id,
      actionType = ActivityActionType.fromStored(actionType),
      title = title,
      detail = detail,
      timestampMillis = timestampMillis,
    )
}

@Dao
interface ActivityDao {
  @Query("SELECT * FROM activity_logs ORDER BY timestampMillis DESC LIMIT :limit")
  fun observeRecentActivities(limit: Int = 200): Flow<List<ActivityLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entity: ActivityLogEntity)

  @Query("DELETE FROM activity_logs")
  suspend fun clearAll()

  @Query(
    "DELETE FROM activity_logs WHERE id NOT IN (SELECT id FROM activity_logs ORDER BY timestampMillis DESC LIMIT :keepCount)",
  )
  suspend fun trimOldEntries(keepCount: Int = 500)
}

interface ActivityRepository {
  val activitiesFlow: Flow<List<ActivityLogEntry>>

  suspend fun logActivity(
    actionType: ActivityActionType,
    title: String,
    detail: String = "",
  )

  suspend fun clearAll()
}

class RoomActivityRepository(private val dao: ActivityDao) : ActivityRepository {
  override val activitiesFlow: Flow<List<ActivityLogEntry>> =
    dao.observeRecentActivities(limit = 200).map { entities ->
      entities.map { it.toDomain() }
    }

  override suspend fun logActivity(
    actionType: ActivityActionType,
    title: String,
    detail: String,
  ) {
    val entity =
      ActivityLogEntity(
        id = UUID.randomUUID().toString(),
        actionType = actionType.name,
        category = actionType.category.name,
        title = title,
        detail = detail,
        timestampMillis = System.currentTimeMillis(),
      )
    dao.insert(entity)
    dao.trimOldEntries(keepCount = 500)
  }

  override suspend fun clearAll() {
    dao.clearAll()
  }
}

class InMemoryActivityRepository : ActivityRepository {
  private val entriesState = MutableStateFlow<List<ActivityLogEntry>>(emptyList())

  override val activitiesFlow: Flow<List<ActivityLogEntry>> = entriesState

  override suspend fun logActivity(
    actionType: ActivityActionType,
    title: String,
    detail: String,
  ) {
    val entry =
      ActivityLogEntry(
        id = UUID.randomUUID().toString(),
        actionType = actionType,
        title = title,
        detail = detail,
        timestampMillis = System.currentTimeMillis(),
      )
    entriesState.update { current ->
      (listOf(entry) + current).take(500)
    }
  }

  override suspend fun clearAll() {
    entriesState.value = emptyList()
  }
}
