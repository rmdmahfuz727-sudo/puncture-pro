package com.puncturepro.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "smoke")
data class SmokeEntity(@PrimaryKey val id: String, val value: String)

@Dao
interface SmokeDao {
    @Insert
    suspend fun insert(row: SmokeEntity)

    @Query("SELECT * FROM smoke")
    suspend fun all(): List<SmokeEntity>
}

@Database(entities = [SmokeEntity::class], version = 1)
abstract class ProDatabase : RoomDatabase() {
    abstract fun smokeDao(): SmokeDao
}
