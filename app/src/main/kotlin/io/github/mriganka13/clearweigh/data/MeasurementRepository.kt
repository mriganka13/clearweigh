package io.github.mriganka13.clearweigh.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BMI
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BMR_KCAL
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BODY_FAT_PCT
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BODY_WATER_MASS_KG
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BODY_WATER_PCT
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_BONE_MASS_KG
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_CLIENT_KEY
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_DEVICE_ADDRESS
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_DEVICE_NAME
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_HEIGHT_CM
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_HEIGHT_FROM_SCALE
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_ID
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_IMPEDANCE_OHM
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_LAST_SYNCED_MS
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_LEAN_BODY_MASS_KG
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_MUSCLE_MASS_KG
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_MUSCLE_PCT
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_PROTOCOL
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_RAW_HEX
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_SCALE_USER_ID
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_SOURCE
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_SYNC_ERROR
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_SYNC_STATUS
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_TIMESTAMP_MS
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_WEIGHT_KG
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.COL_ZONE_OFFSET_SEC
import io.github.mriganka13.clearweigh.data.MeasurementDatabaseHelper.Companion.TABLE_MEASUREMENTS
import io.github.mriganka13.clearweigh.model.MeasurementSource
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class MeasurementRepository(context: Context) {
    private val dbHelper = MeasurementDatabaseHelper(context.applicationContext)
    private val _measurements = MutableStateFlow<List<ScaleMeasurement>>(emptyList())
    val measurements: StateFlow<List<ScaleMeasurement>> = _measurements.asStateFlow()

    suspend fun loadAll() {
        _measurements.value = queryAll()
    }

    /**
     * Inserts a new measurement or updates the existing row if [measurement.clientKey] already
     * exists (for example, when a body-composition packet enriches a weight packet moments later).
     */
    suspend fun upsert(measurement: ScaleMeasurement): ScaleMeasurement = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val existing = findByClientKey(db, measurement.clientKey)
        val saved = if (existing == null) {
            val values = measurement.toContentValues()
            val rowId = db.insertOrThrow(TABLE_MEASUREMENTS, null, values)
            measurement.copy(id = rowId)
        } else {
            val merged = measurement.copy(
                id = existing.id,
                bodyFatPercent = measurement.bodyFatPercent ?: existing.bodyFatPercent,
                bodyWaterPercent = measurement.bodyWaterPercent ?: existing.bodyWaterPercent,
                bodyWaterMassKg = measurement.bodyWaterMassKg ?: existing.bodyWaterMassKg,
                musclePercent = measurement.musclePercent ?: existing.musclePercent,
                muscleMassKg = measurement.muscleMassKg ?: existing.muscleMassKg,
                leanBodyMassKg = measurement.leanBodyMassKg ?: existing.leanBodyMassKg,
                boneMassKg = measurement.boneMassKg ?: existing.boneMassKg,
                bmrKcalPerDay = measurement.bmrKcalPerDay ?: existing.bmrKcalPerDay,
                bmi = measurement.bmi ?: existing.bmi,
                impedanceOhm = measurement.impedanceOhm ?: existing.impedanceOhm,
                heightCm = measurement.heightCm ?: existing.heightCm,
                heightFromScale = measurement.heightFromScale || existing.heightFromScale,
                scaleUserId = measurement.scaleUserId ?: existing.scaleUserId,
                rawHex = listOfNotNull(existing.rawHex, measurement.rawHex).distinct().joinToString(" | ").ifBlank { null },
                syncStatus = SyncStatus.PENDING,
                syncError = null,
            )
            db.update(
                TABLE_MEASUREMENTS,
                merged.toContentValues(),
                "$COL_ID = ?",
                arrayOf(existing.id.toString()),
            )
            merged
        }
        _measurements.value = queryAllInternal(db)
        saved
    }

    suspend fun updateSyncStatus(
        id: Long,
        status: SyncStatus,
        error: String? = null,
        syncedAtMillis: Long? = null,
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(COL_SYNC_STATUS, status.name)
            if (error != null) put(COL_SYNC_ERROR, error) else putNull(COL_SYNC_ERROR)
            if (syncedAtMillis != null) put(COL_LAST_SYNCED_MS, syncedAtMillis)
        }
        db.update(TABLE_MEASUREMENTS, values, "$COL_ID = ?", arrayOf(id.toString()))
        _measurements.value = queryAllInternal(db)
    }

    suspend fun deleteById(id: Long) = deleteByIds(listOf(id))

    suspend fun deleteByIds(ids: Collection<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            ids.chunked(500).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val args = chunk.map { it.toString() }.toTypedArray()
                db.delete(TABLE_MEASUREMENTS, "$COL_ID IN ($placeholders)", args)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _measurements.value = queryAllInternal(db)
    }

    suspend fun getPendingMeasurements(): List<ScaleMeasurement> = withContext(Dispatchers.IO) {
        _measurements.value.filter { it.syncStatus == SyncStatus.PENDING || it.syncStatus == SyncStatus.FAILED }
    }

    private suspend fun queryAll(): List<ScaleMeasurement> = withContext(Dispatchers.IO) {
        queryAllInternal(dbHelper.readableDatabase)
    }

    private fun queryAllInternal(db: android.database.sqlite.SQLiteDatabase): List<ScaleMeasurement> {
        val rows = mutableListOf<ScaleMeasurement>()
        db.query(
            TABLE_MEASUREMENTS,
            null,
            null,
            null,
            null,
            null,
            "$COL_TIMESTAMP_MS DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows.add(cursor.toMeasurement())
            }
        }
        return rows
    }

    private fun findByClientKey(
        db: android.database.sqlite.SQLiteDatabase,
        clientKey: String,
    ): ScaleMeasurement? {
        db.query(
            TABLE_MEASUREMENTS,
            null,
            "$COL_CLIENT_KEY = ?",
            arrayOf(clientKey),
            null,
            null,
            null,
            "1",
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toMeasurement() else null
        }
    }

    private fun ScaleMeasurement.toContentValues(): ContentValues = ContentValues().apply {
        put(COL_CLIENT_KEY, clientKey)
        put(COL_TIMESTAMP_MS, timestampEpochMillis)
        put(COL_ZONE_OFFSET_SEC, zoneOffsetSeconds)
        put(COL_WEIGHT_KG, weightKg)
        putOptionalDouble(COL_BODY_FAT_PCT, bodyFatPercent)
        putOptionalDouble(COL_BODY_WATER_PCT, bodyWaterPercent)
        putOptionalDouble(COL_BODY_WATER_MASS_KG, bodyWaterMassKg)
        putOptionalDouble(COL_MUSCLE_PCT, musclePercent)
        putOptionalDouble(COL_MUSCLE_MASS_KG, muscleMassKg)
        putOptionalDouble(COL_LEAN_BODY_MASS_KG, leanBodyMassKg)
        putOptionalDouble(COL_BONE_MASS_KG, boneMassKg)
        putOptionalDouble(COL_BMR_KCAL, bmrKcalPerDay)
        putOptionalDouble(COL_BMI, bmi)
        putOptionalDouble(COL_IMPEDANCE_OHM, impedanceOhm)
        putOptionalDouble(COL_HEIGHT_CM, heightCm)
        put(COL_HEIGHT_FROM_SCALE, if (heightFromScale) 1 else 0)
        if (scaleUserId != null) put(COL_SCALE_USER_ID, scaleUserId) else putNull(COL_SCALE_USER_ID)
        put(COL_SOURCE, source.name)
        if (protocolType != null) put(COL_PROTOCOL, protocolType.name) else putNull(COL_PROTOCOL)
        if (deviceName != null) put(COL_DEVICE_NAME, deviceName) else putNull(COL_DEVICE_NAME)
        if (deviceAddress != null) put(COL_DEVICE_ADDRESS, deviceAddress) else putNull(COL_DEVICE_ADDRESS)
        if (rawHex != null) put(COL_RAW_HEX, rawHex) else putNull(COL_RAW_HEX)
        put(COL_SYNC_STATUS, syncStatus.name)
        if (syncError != null) put(COL_SYNC_ERROR, syncError) else putNull(COL_SYNC_ERROR)
        if (lastSyncedEpochMillis != null) put(COL_LAST_SYNCED_MS, lastSyncedEpochMillis) else putNull(COL_LAST_SYNCED_MS)
    }

    private fun ContentValues.putOptionalDouble(key: String, value: Double?) {
        if (value != null && value.isFinite()) put(key, value) else putNull(key)
    }

    private fun Cursor.toMeasurement(): ScaleMeasurement = ScaleMeasurement(
        id = getLong(getColumnIndexOrThrow(COL_ID)),
        clientKey = getString(getColumnIndexOrThrow(COL_CLIENT_KEY)),
        timestampEpochMillis = getLong(getColumnIndexOrThrow(COL_TIMESTAMP_MS)),
        zoneOffsetSeconds = getInt(getColumnIndexOrThrow(COL_ZONE_OFFSET_SEC)),
        weightKg = getDouble(getColumnIndexOrThrow(COL_WEIGHT_KG)),
        bodyFatPercent = getOptionalDouble(COL_BODY_FAT_PCT),
        bodyWaterPercent = getOptionalDouble(COL_BODY_WATER_PCT),
        bodyWaterMassKg = getOptionalDouble(COL_BODY_WATER_MASS_KG),
        musclePercent = getOptionalDouble(COL_MUSCLE_PCT),
        muscleMassKg = getOptionalDouble(COL_MUSCLE_MASS_KG),
        leanBodyMassKg = getOptionalDouble(COL_LEAN_BODY_MASS_KG),
        boneMassKg = getOptionalDouble(COL_BONE_MASS_KG),
        bmrKcalPerDay = getOptionalDouble(COL_BMR_KCAL),
        bmi = getOptionalDouble(COL_BMI),
        impedanceOhm = getOptionalDouble(COL_IMPEDANCE_OHM),
        heightCm = getOptionalDouble(COL_HEIGHT_CM),
        heightFromScale = getOptionalInt(COL_HEIGHT_FROM_SCALE) == 1,
        scaleUserId = getOptionalInt(COL_SCALE_USER_ID),
        source = runCatching { MeasurementSource.valueOf(getString(getColumnIndexOrThrow(COL_SOURCE))) }
            .getOrDefault(MeasurementSource.BLE_SCALE),
        protocolType = getOptionalString(COL_PROTOCOL)?.let { raw ->
            runCatching { ScaleProtocolType.valueOf(raw) }.getOrNull()
        },
        deviceName = getOptionalString(COL_DEVICE_NAME),
        deviceAddress = getOptionalString(COL_DEVICE_ADDRESS),
        rawHex = getOptionalString(COL_RAW_HEX),
        syncStatus = runCatching { SyncStatus.valueOf(getString(getColumnIndexOrThrow(COL_SYNC_STATUS))) }
            .getOrDefault(SyncStatus.PENDING),
        syncError = getOptionalString(COL_SYNC_ERROR),
        lastSyncedEpochMillis = getOptionalLong(COL_LAST_SYNCED_MS),
    )

    private fun Cursor.getOptionalDouble(col: String): Double? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getDouble(idx)
    }

    private fun Cursor.getOptionalInt(col: String): Int? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getInt(idx)
    }

    private fun Cursor.getOptionalLong(col: String): Long? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getLong(idx)
    }

    private fun Cursor.getOptionalString(col: String): String? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getString(idx)
    }
}
