package io.github.mriganka13.clearweigh.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class MeasurementDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context,
    DB_NAME,
    null,
    DB_VERSION,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEASUREMENTS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_CLIENT_KEY TEXT NOT NULL UNIQUE,
                $COL_TIMESTAMP_MS INTEGER NOT NULL,
                $COL_ZONE_OFFSET_SEC INTEGER NOT NULL,
                $COL_WEIGHT_KG REAL NOT NULL,
                $COL_BODY_FAT_PCT REAL,
                $COL_BODY_WATER_PCT REAL,
                $COL_BODY_WATER_MASS_KG REAL,
                $COL_MUSCLE_PCT REAL,
                $COL_MUSCLE_MASS_KG REAL,
                $COL_LEAN_BODY_MASS_KG REAL,
                $COL_BONE_MASS_KG REAL,
                $COL_BMR_KCAL REAL,
                $COL_BMI REAL,
                $COL_IMPEDANCE_OHM REAL,
                $COL_HEIGHT_CM REAL,
                $COL_HEIGHT_FROM_SCALE INTEGER NOT NULL DEFAULT 0,
                $COL_SCALE_USER_ID INTEGER,
                $COL_SOURCE TEXT NOT NULL,
                $COL_PROTOCOL TEXT,
                $COL_DEVICE_NAME TEXT,
                $COL_DEVICE_ADDRESS TEXT,
                $COL_RAW_HEX TEXT,
                $COL_SYNC_STATUS TEXT NOT NULL,
                $COL_SYNC_ERROR TEXT,
                $COL_LAST_SYNCED_MS INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_measurements_ts ON $TABLE_MEASUREMENTS ($COL_TIMESTAMP_MS DESC)",
        )
        db.execSQL(
            "CREATE INDEX idx_measurements_sync ON $TABLE_MEASUREMENTS ($COL_SYNC_STATUS)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "ALTER TABLE $TABLE_MEASUREMENTS ADD COLUMN $COL_HEIGHT_FROM_SCALE INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    companion object {
        const val DB_NAME = "clearweigh.db"
        const val DB_VERSION = 2
        const val TABLE_MEASUREMENTS = "measurements"

        const val COL_ID = "id"
        const val COL_CLIENT_KEY = "client_key"
        const val COL_TIMESTAMP_MS = "timestamp_ms"
        const val COL_ZONE_OFFSET_SEC = "zone_offset_sec"
        const val COL_WEIGHT_KG = "weight_kg"
        const val COL_BODY_FAT_PCT = "body_fat_pct"
        const val COL_BODY_WATER_PCT = "body_water_pct"
        const val COL_BODY_WATER_MASS_KG = "body_water_mass_kg"
        const val COL_MUSCLE_PCT = "muscle_pct"
        const val COL_MUSCLE_MASS_KG = "muscle_mass_kg"
        const val COL_LEAN_BODY_MASS_KG = "lean_body_mass_kg"
        const val COL_BONE_MASS_KG = "bone_mass_kg"
        const val COL_BMR_KCAL = "bmr_kcal"
        const val COL_BMI = "bmi"
        const val COL_IMPEDANCE_OHM = "impedance_ohm"
        const val COL_HEIGHT_CM = "height_cm"
        const val COL_HEIGHT_FROM_SCALE = "height_from_scale"
        const val COL_SCALE_USER_ID = "scale_user_id"
        const val COL_SOURCE = "source"
        const val COL_PROTOCOL = "protocol"
        const val COL_DEVICE_NAME = "device_name"
        const val COL_DEVICE_ADDRESS = "device_address"
        const val COL_RAW_HEX = "raw_hex"
        const val COL_SYNC_STATUS = "sync_status"
        const val COL_SYNC_ERROR = "sync_error"
        const val COL_LAST_SYNCED_MS = "last_synced_ms"
    }
}
