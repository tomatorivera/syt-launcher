package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** A favorite app and its place in the list, lowest first. */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val packageName: String,
    val position: Int,
)

@Dao
abstract class FavoriteDao {
    @Query("SELECT packageName FROM favorites ORDER BY position")
    abstract fun observeAll(): Flow<List<String>>

    @Query("SELECT packageName FROM favorites ORDER BY position")
    protected abstract suspend fun getAll(): List<String>

    /** Adds [packageName] at the end; it stays where it is if it is already a favorite. */
    @Query(
        "INSERT OR IGNORE INTO favorites (packageName, position) " +
            "VALUES (:packageName, (SELECT COALESCE(MAX(position), -1) + 1 FROM favorites))",
    )
    abstract suspend fun add(packageName: String)

    @Query("DELETE FROM favorites WHERE packageName = :packageName")
    abstract suspend fun remove(packageName: String)

    @Query("DELETE FROM favorites")
    protected abstract suspend fun clear()

    @Insert
    protected abstract suspend fun insert(favorites: List<FavoriteEntity>)

    /** Stores the order that [reorder] makes of the current one, in one transaction. */
    @Transaction
    open suspend fun update(reorder: (List<String>) -> List<String>) {
        val reordered = reorder(getAll())
        clear()
        insert(reordered.mapIndexed { position, packageName -> FavoriteEntity(packageName, position) })
    }
}

/**
 * The favorite apps, as package names in the order the user chose. They restrict nothing, so every change applies at
 * once.
 */
class FavoriteRepository(private val dao: FavoriteDao) {
    val favorites: Flow<List<String>> = dao.observeAll()

    suspend fun add(packageName: String) {
        dao.add(packageName)
        DiagnosticLog.current.info(LogComponent.Launcher, "Favorite added: $packageName")
    }

    suspend fun remove(packageName: String) {
        dao.remove(packageName)
        DiagnosticLog.current.info(LogComponent.Launcher, "Favorite removed: $packageName")
    }

    suspend fun reorder(order: (List<String>) -> List<String>) = dao.update(order)
}
