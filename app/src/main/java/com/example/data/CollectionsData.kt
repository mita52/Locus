package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

enum class CollectionAccentColor(val colorIndex: Int) {
  BLUE(0),
  INDIGO(1),
  TEAL(2),
  AMBER(3),
  ROSE(4),
  VIOLET(5);

  companion object {
    fun fromIndex(index: Int): CollectionAccentColor =
      entries.firstOrNull { it.colorIndex == index } ?: BLUE
  }
}

enum class PinCollectionResult {
  PINNED,
  UNPINNED,
  LIMIT_REACHED,
}

data class FileCollectionSummary(
  val id: String,
  val name: String,
  val colorIndex: Int,
  val itemCount: Int,
  val isPinned: Boolean = false,
  val pinnedAtMillis: Long = 0L,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

data class CollectionEntryItem(
  val collectionId: String,
  val item: StorageItem,
  val addedAtMillis: Long,
  val existsOnStorage: Boolean = true,
)

@Entity(tableName = "collections")
data class CollectionEntity(
  @androidx.room.PrimaryKey val id: String,
  val name: String,
  val colorIndex: Int = 0,
  val isPinned: Boolean = false,
  val pinnedAtMillis: Long = 0L,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Entity(
  tableName = "collection_items",
  primaryKeys = ["collectionId", "itemPath"],
  foreignKeys = [
    ForeignKey(
      entity = CollectionEntity::class,
      parentColumns = ["id"],
      childColumns = ["collectionId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index(value = ["collectionId"]), Index(value = ["itemPath"])],
)
data class CollectionItemEntity(
  val collectionId: String,
  val itemPath: String,
  val parentPath: String,
  val displayName: String,
  val extension: String?,
  val mimeType: String,
  val sizeBytes: Long?,
  val lastModifiedMillis: Long?,
  val isDirectory: Boolean,
  val isSaf: Boolean,
  val safTreeUri: String?,
  val safDocumentId: String?,
  val addedAtMillis: Long,
) {
  fun toStorageItem(): StorageItem =
    StorageItem(
      path = itemPath,
      parentPath = parentPath,
      displayName = displayName,
      extension = extension,
      mimeType = mimeType,
      sizeBytes = sizeBytes,
      lastModifiedMillis = lastModifiedMillis,
      isDirectory = isDirectory,
      isSaf = isSaf,
      safTreeUri = safTreeUri,
      safDocumentId = safDocumentId,
    )

  companion object {
    fun fromStorageItem(
      collectionId: String,
      item: StorageItem,
      addedAtMillis: Long,
    ): CollectionItemEntity =
      CollectionItemEntity(
        collectionId = collectionId,
        itemPath = item.path,
        parentPath = item.parentPath,
        displayName = item.displayName,
        extension = item.extension,
        mimeType = item.mimeType,
        sizeBytes = item.sizeBytes,
        lastModifiedMillis = item.lastModifiedMillis,
        isDirectory = item.isDirectory,
        isSaf = item.isSaf,
        safTreeUri = item.safTreeUri,
        safDocumentId = item.safDocumentId,
        addedAtMillis = addedAtMillis,
      )
  }
}

data class CollectionSummaryTuple(
  val id: String,
  val name: String,
  val colorIndex: Int,
  val isPinned: Boolean,
  val pinnedAtMillis: Long,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val itemCount: Int,
)

data class CollectionMembershipTuple(
  val collectionId: String,
  val itemPath: String,
)

@Dao
interface CollectionDao {

  @Query(
    """
    SELECT c.id, c.name, c.colorIndex, c.isPinned, c.pinnedAtMillis, c.createdAtMillis, c.updatedAtMillis, COUNT(ci.itemPath) AS itemCount
    FROM collections c
    LEFT JOIN collection_items ci ON c.id = ci.collectionId
    GROUP BY c.id
    ORDER BY c.isPinned DESC, c.pinnedAtMillis DESC, c.updatedAtMillis DESC, c.createdAtMillis DESC
    """,
  )
  fun observeCollectionSummaries(): Flow<List<CollectionSummaryTuple>>

  @Query(
    "SELECT * FROM collection_items WHERE collectionId = :collectionId ORDER BY addedAtMillis DESC, displayName ASC",
  )
  fun observeItemsForCollection(collectionId: String): Flow<List<CollectionItemEntity>>

  @Query("SELECT collectionId, itemPath FROM collection_items")
  fun observeAllMemberships(): Flow<List<CollectionMembershipTuple>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCollection(entity: CollectionEntity)

  @Query(
    "UPDATE collections SET name = :name, colorIndex = :colorIndex, updatedAtMillis = :updatedAtMillis WHERE id = :collectionId",
  )
  suspend fun updateCollection(
    collectionId: String,
    name: String,
    colorIndex: Int,
    updatedAtMillis: Long,
  )

  @Query("SELECT COUNT(*) FROM collections WHERE isPinned = 1")
  suspend fun countPinnedCollections(): Int

  @Query("SELECT isPinned FROM collections WHERE id = :collectionId")
  suspend fun isCollectionPinned(collectionId: String): Boolean?

  @Query(
    "UPDATE collections SET isPinned = :isPinned, pinnedAtMillis = :pinnedAtMillis WHERE id = :collectionId",
  )
  suspend fun setCollectionPinned(
    collectionId: String,
    isPinned: Boolean,
    pinnedAtMillis: Long,
  )

  @Query("UPDATE collections SET updatedAtMillis = :updatedAtMillis WHERE id = :collectionId")
  suspend fun touchCollection(collectionId: String, updatedAtMillis: Long)

  @Query("DELETE FROM collections WHERE id = :collectionId")
  suspend fun deleteCollectionById(collectionId: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertItems(items: List<CollectionItemEntity>)

  @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND itemPath IN (:itemPaths)")
  suspend fun removeItems(collectionId: String, itemPaths: List<String>)

  @Query(
    """
    UPDATE collection_items
    SET itemPath = :newPath,
        parentPath = :newParentPath,
        displayName = :newDisplayName,
        extension = :newExtension,
        mimeType = :newMimeType,
        sizeBytes = :newSizeBytes,
        lastModifiedMillis = :newLastModifiedMillis,
        safDocumentId = :newSafDocumentId
    WHERE itemPath = :oldPath
    """,
  )
  suspend fun updateItemMetadataByPath(
    oldPath: String,
    newPath: String,
    newParentPath: String,
    newDisplayName: String,
    newExtension: String?,
    newMimeType: String,
    newSizeBytes: Long?,
    newLastModifiedMillis: Long?,
    newSafDocumentId: String?,
  )
}

@Database(
  entities = [CollectionEntity::class, CollectionItemEntity::class, ActivityLogEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class LocusCollectionsDatabase : RoomDatabase() {
  abstract fun collectionDao(): CollectionDao

  abstract fun activityDao(): ActivityDao

  companion object {
    @Volatile private var instance: LocusCollectionsDatabase? = null

    val MIGRATION_1_2: Migration =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE collections ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE collections ADD COLUMN pinnedAtMillis INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `activity_logs` (
              `id` TEXT NOT NULL,
              `actionType` TEXT NOT NULL,
              `category` TEXT NOT NULL,
              `title` TEXT NOT NULL,
              `detail` TEXT NOT NULL,
              `timestampMillis` INTEGER NOT NULL,
              PRIMARY KEY(`id`)
            )
            """.trimIndent(),
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_activity_logs_timestampMillis` ON `activity_logs` (`timestampMillis`)",
          )
        }
      }

    fun getInstance(context: Context): LocusCollectionsDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                LocusCollectionsDatabase::class.java,
                "locus_collections.db",
              )
              .addMigrations(MIGRATION_1_2)
              .build()
              .also { instance = it }
        }
    }
  }
}

interface CollectionRepository {
  companion object {
    const val MAX_PINNED_COLLECTIONS = 50
  }

  val collectionsFlow: Flow<List<FileCollectionSummary>>
  val membershipsFlow: Flow<Map<String, Set<String>>>

  fun observeCollectionItems(collectionId: String): Flow<List<CollectionEntryItem>>

  suspend fun createCollection(name: String, colorIndex: Int = 0): FileCollectionSummary

  suspend fun updateCollection(collectionId: String, name: String, colorIndex: Int)

  suspend fun setCollectionPinned(collectionId: String, pinned: Boolean): PinCollectionResult

  suspend fun deleteCollection(collectionId: String)

  suspend fun addItemsToCollection(collectionId: String, items: List<StorageItem>)

  suspend fun removeItemsFromCollection(collectionId: String, itemPaths: List<String>)

  suspend fun updateRenamedItem(oldPath: String, updatedItem: StorageItem)
}

class RoomCollectionRepository(private val dao: CollectionDao) : CollectionRepository {

  override val collectionsFlow: Flow<List<FileCollectionSummary>> =
    dao.observeCollectionSummaries().map { tuples ->
      tuples.map { tuple ->
        FileCollectionSummary(
          id = tuple.id,
          name = tuple.name,
          colorIndex = tuple.colorIndex,
          itemCount = tuple.itemCount,
          isPinned = tuple.isPinned,
          pinnedAtMillis = tuple.pinnedAtMillis,
          createdAtMillis = tuple.createdAtMillis,
          updatedAtMillis = tuple.updatedAtMillis,
        )
      }
    }

  override val membershipsFlow: Flow<Map<String, Set<String>>> =
    dao.observeAllMemberships().map { rows ->
      val grouped = LinkedHashMap<String, MutableSet<String>>()
      for (row in rows) {
        grouped.getOrPut(row.itemPath) { LinkedHashSet() }.add(row.collectionId)
      }
      grouped
    }

  override fun observeCollectionItems(collectionId: String): Flow<List<CollectionEntryItem>> =
    dao.observeItemsForCollection(collectionId).map { entities ->
      entities.map { entity ->
        CollectionEntryItem(
          collectionId = entity.collectionId,
          item = entity.toStorageItem(),
          addedAtMillis = entity.addedAtMillis,
          existsOnStorage = true,
        )
      }
    }

  override suspend fun createCollection(name: String, colorIndex: Int): FileCollectionSummary {
    val cleanName = name.trim()
    val now = System.currentTimeMillis()
    val id = UUID.randomUUID().toString()
    val entity =
      CollectionEntity(
        id = id,
        name = cleanName,
        colorIndex = colorIndex,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
    dao.upsertCollection(entity)
    return FileCollectionSummary(
      id = id,
      name = cleanName,
      colorIndex = colorIndex,
      itemCount = 0,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
  }

  override suspend fun updateCollection(collectionId: String, name: String, colorIndex: Int) {
    dao.updateCollection(
      collectionId = collectionId,
      name = name.trim(),
      colorIndex = colorIndex,
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  override suspend fun setCollectionPinned(
    collectionId: String,
    pinned: Boolean,
  ): PinCollectionResult {
    return if (pinned) {
      val alreadyPinned = dao.isCollectionPinned(collectionId) == true
      if (!alreadyPinned && dao.countPinnedCollections() >= CollectionRepository.MAX_PINNED_COLLECTIONS) {
        PinCollectionResult.LIMIT_REACHED
      } else {
        dao.setCollectionPinned(
          collectionId = collectionId,
          isPinned = true,
          pinnedAtMillis = System.currentTimeMillis(),
        )
        PinCollectionResult.PINNED
      }
    } else {
      dao.setCollectionPinned(
        collectionId = collectionId,
        isPinned = false,
        pinnedAtMillis = 0L,
      )
      PinCollectionResult.UNPINNED
    }
  }

  override suspend fun deleteCollection(collectionId: String) {
    dao.deleteCollectionById(collectionId)
  }

  override suspend fun addItemsToCollection(collectionId: String, items: List<StorageItem>) {
    if (items.isEmpty()) return
    val baseTime = System.currentTimeMillis()
    val entities =
      items.mapIndexed { index, item ->
        CollectionItemEntity.fromStorageItem(
          collectionId = collectionId,
          item = item,
          addedAtMillis = baseTime + index,
        )
      }
    dao.insertItems(entities)
    dao.touchCollection(collectionId, baseTime)
  }

  override suspend fun removeItemsFromCollection(collectionId: String, itemPaths: List<String>) {
    if (itemPaths.isEmpty()) return
    dao.removeItems(collectionId, itemPaths)
    dao.touchCollection(collectionId, System.currentTimeMillis())
  }

  override suspend fun updateRenamedItem(oldPath: String, updatedItem: StorageItem) {
    dao.updateItemMetadataByPath(
      oldPath = oldPath,
      newPath = updatedItem.path,
      newParentPath = updatedItem.parentPath,
      newDisplayName = updatedItem.displayName,
      newExtension = updatedItem.extension,
      newMimeType = updatedItem.mimeType,
      newSizeBytes = updatedItem.sizeBytes,
      newLastModifiedMillis = updatedItem.lastModifiedMillis,
      newSafDocumentId = updatedItem.safDocumentId,
    )
  }
}

class InMemoryCollectionRepository : CollectionRepository {
  private val collectionsState = MutableStateFlow<List<CollectionEntity>>(emptyList())
  private val itemsState = MutableStateFlow<List<CollectionItemEntity>>(emptyList())

  override val collectionsFlow: Flow<List<FileCollectionSummary>> =
    combine(collectionsState, itemsState) { collections, items ->
      val counts = items.groupingBy { it.collectionId }.eachCount()
      collections
        .map { c ->
          FileCollectionSummary(
            id = c.id,
            name = c.name,
            colorIndex = c.colorIndex,
            itemCount = counts[c.id] ?: 0,
            isPinned = c.isPinned,
            pinnedAtMillis = c.pinnedAtMillis,
            createdAtMillis = c.createdAtMillis,
            updatedAtMillis = c.updatedAtMillis,
          )
        }
        .sortedWith(
          compareByDescending<FileCollectionSummary> { it.isPinned }
            .thenByDescending { it.pinnedAtMillis }
            .thenByDescending { it.updatedAtMillis }
            .thenByDescending { it.createdAtMillis },
        )
    }

  override val membershipsFlow: Flow<Map<String, Set<String>>> =
    itemsState.map { items ->
      val grouped = LinkedHashMap<String, MutableSet<String>>()
      for (item in items) {
        grouped.getOrPut(item.itemPath) { LinkedHashSet() }.add(item.collectionId)
      }
      grouped
    }

  override fun observeCollectionItems(collectionId: String): Flow<List<CollectionEntryItem>> =
    itemsState.map { items ->
      items
        .filter { it.collectionId == collectionId }
        .sortedByDescending { it.addedAtMillis }
        .map { entity ->
          CollectionEntryItem(
            collectionId = entity.collectionId,
            item = entity.toStorageItem(),
            addedAtMillis = entity.addedAtMillis,
            existsOnStorage = true,
          )
        }
    }

  override suspend fun createCollection(name: String, colorIndex: Int): FileCollectionSummary {
    val cleanName = name.trim()
    val now = System.currentTimeMillis()
    val id = UUID.randomUUID().toString()
    val entity =
      CollectionEntity(
        id = id,
        name = cleanName,
        colorIndex = colorIndex,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
    collectionsState.update { it + entity }
    return FileCollectionSummary(
      id = id,
      name = cleanName,
      colorIndex = colorIndex,
      itemCount = 0,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
  }

  override suspend fun updateCollection(collectionId: String, name: String, colorIndex: Int) {
    val now = System.currentTimeMillis()
    collectionsState.update { list ->
      list.map {
        if (it.id == collectionId) it.copy(name = name.trim(), colorIndex = colorIndex, updatedAtMillis = now)
        else it
      }
    }
  }

  override suspend fun setCollectionPinned(
    collectionId: String,
    pinned: Boolean,
  ): PinCollectionResult {
    var result = if (pinned) PinCollectionResult.PINNED else PinCollectionResult.UNPINNED
    collectionsState.update { list ->
      if (pinned) {
        val target = list.firstOrNull { it.id == collectionId }
        val alreadyPinned = target?.isPinned == true
        val pinnedCount = list.count { it.isPinned }
        if (!alreadyPinned && pinnedCount >= CollectionRepository.MAX_PINNED_COLLECTIONS) {
          result = PinCollectionResult.LIMIT_REACHED
          list
        } else {
          val now = System.currentTimeMillis()
          list.map { if (it.id == collectionId) it.copy(isPinned = true, pinnedAtMillis = now) else it }
        }
      } else {
        list.map { if (it.id == collectionId) it.copy(isPinned = false, pinnedAtMillis = 0L) else it }
      }
    }
    return result
  }

  override suspend fun deleteCollection(collectionId: String) {
    collectionsState.update { list -> list.filterNot { it.id == collectionId } }
    itemsState.update { list -> list.filterNot { it.collectionId == collectionId } }
  }

  override suspend fun addItemsToCollection(collectionId: String, items: List<StorageItem>) {
    if (items.isEmpty()) return
    val baseTime = System.currentTimeMillis()
    val newEntities =
      items.mapIndexed { index, item ->
        CollectionItemEntity.fromStorageItem(collectionId, item, baseTime + index)
      }
    val newPaths = items.map { it.path }.toSet()
    itemsState.update { list ->
      list.filterNot { it.collectionId == collectionId && it.itemPath in newPaths } + newEntities
    }
    collectionsState.update { list ->
      list.map { if (it.id == collectionId) it.copy(updatedAtMillis = baseTime) else it }
    }
  }

  override suspend fun removeItemsFromCollection(collectionId: String, itemPaths: List<String>) {
    if (itemPaths.isEmpty()) return
    val pathSet = itemPaths.toSet()
    val now = System.currentTimeMillis()
    itemsState.update { list ->
      list.filterNot { it.collectionId == collectionId && it.itemPath in pathSet }
    }
    collectionsState.update { list ->
      list.map { if (it.id == collectionId) it.copy(updatedAtMillis = now) else it }
    }
  }

  override suspend fun updateRenamedItem(oldPath: String, updatedItem: StorageItem) {
    itemsState.update { list ->
      list.map { entity ->
        if (entity.itemPath == oldPath) {
          entity.copy(
            itemPath = updatedItem.path,
            parentPath = updatedItem.parentPath,
            displayName = updatedItem.displayName,
            extension = updatedItem.extension,
            mimeType = updatedItem.mimeType,
            sizeBytes = updatedItem.sizeBytes,
            lastModifiedMillis = updatedItem.lastModifiedMillis,
            safDocumentId = updatedItem.safDocumentId,
          )
        } else {
          entity
        }
      }
    }
  }
}
