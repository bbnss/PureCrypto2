package com.bbnss.purecrypto2.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MarketCoinEntity::class,
        SparklineEntity::class,
        MarketStatusEntity::class,
        FavoriteEntity::class,
        TransactionEntity::class,
        AlertEntity::class,
        HistoryEntity::class,
        KvEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun marketDao(): MarketDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun transactionDao(): TransactionDao
    abstract fun alertDao(): AlertDao
    abstract fun cacheDao(): CacheDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "purecrypto.db").build()
    }
}
