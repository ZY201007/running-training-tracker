package com.runningplan.trainer.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.runningplan.trainer.RunSessionData

/** 带数据库主键的跑步记录，供列表与详情页展示。 */
data class RunRecord(
    val id: Long,
    val startTimeMs: Long,
    val durationMs: Long,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Double,
    val pointCount: Int
)

/**
 * 跑步记录持久化：使用 Android 原生 SQLiteOpenHelper，无第三方 ORM 依赖。
 * 字段与 [RunSessionData] 一一对应，额外自增主键用于详情查询和删除。
 */
class RunDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "running_trainer.db"
        private const val DB_VERSION = 1

        const val TABLE_NAME = "run_records"
        const val COL_ID = "_id"
        const val COL_START_TIME = "start_time_ms"
        const val COL_DURATION = "duration_ms"
        const val COL_DISTANCE = "distance_meters"
        const val COL_PACE = "avg_pace_sec_per_km"
        const val COL_POINTS = "point_count"

        private const val CREATE_TABLE = """
            CREATE TABLE $TABLE_NAME (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_START_TIME INTEGER NOT NULL,
                $COL_DURATION INTEGER NOT NULL,
                $COL_DISTANCE REAL NOT NULL,
                $COL_PACE REAL NOT NULL,
                $COL_POINTS INTEGER NOT NULL
            )
        """

        @Volatile
        private var instance: RunDatabase? = null

        fun getInstance(context: Context): RunDatabase = instance ?: synchronized(this) {
            instance ?: RunDatabase(context.applicationContext).also { instance = it }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(CREATE_TABLE)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 当前只有 v1；后续升级时可在此做 migrate 而非直接删表。
        db.execSQL("DROP TABLE IF EXISTS $TABLE_NAME")
        onCreate(db)
    }

    /** 插入一条跑步记录，返回自增主键；失败时返回 -1。 */
    fun insert(data: RunSessionData): Long {
        val values = ContentValues().apply {
            put(COL_START_TIME, data.startTimeMs)
            put(COL_DURATION, data.durationMs)
            put(COL_DISTANCE, data.distanceMeters)
            put(COL_PACE, data.avgPaceSecPerKm)
            put(COL_POINTS, data.pointCount)
        }
        return writableDatabase.insert(TABLE_NAME, null, values)
    }

    /** 按开始时间倒序返回全部记录。 */
    fun getAll(): List<RunRecord> {
        val cursor = readableDatabase.query(
            TABLE_NAME,
            null,
            null,
            null,
            null,
            null,
            "$COL_START_TIME DESC"
        )
        return cursor.use { c ->
            val result = mutableListOf<RunRecord>()
            while (c.moveToNext()) result += c.toRecord()
            result
        }
    }

    /** 按主键查询单条记录。 */
    fun getById(id: Long): RunRecord? {
        val cursor = readableDatabase.query(
            TABLE_NAME,
            null,
            "$COL_ID = ?",
            arrayOf(id.toString()),
            null,
            null,
            null
        )
        return cursor.use { c -> if (c.moveToFirst()) c.toRecord() else null }
    }

    /** 删除一条记录，返回受影响行数。 */
    fun delete(id: Long): Int = writableDatabase.delete(TABLE_NAME, "$COL_ID = ?", arrayOf(id.toString()))

    private fun Cursor.toRecord(): RunRecord = RunRecord(
        id = getLong(getColumnIndexOrThrow(COL_ID)),
        startTimeMs = getLong(getColumnIndexOrThrow(COL_START_TIME)),
        durationMs = getLong(getColumnIndexOrThrow(COL_DURATION)),
        distanceMeters = getDouble(getColumnIndexOrThrow(COL_DISTANCE)),
        avgPaceSecPerKm = getDouble(getColumnIndexOrThrow(COL_PACE)),
        pointCount = getInt(getColumnIndexOrThrow(COL_POINTS))
    )
}
