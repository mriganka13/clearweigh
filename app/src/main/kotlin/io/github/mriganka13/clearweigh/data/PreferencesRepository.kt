package io.github.mriganka13.clearweigh.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.UserPreferences
import io.github.mriganka13.clearweigh.model.WeightUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.scaleSyncDataStore by preferencesDataStore(name = "clearweigh_prefs")

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val WEIGHT_UNIT = stringPreferencesKey("weight_unit")
        val HEIGHT_CM = doublePreferencesKey("height_cm")
        val HEIGHT_CONFIGURED = booleanPreferencesKey("height_configured")
        val AGE_YEARS = intPreferencesKey("age_years")
        val IS_MALE = booleanPreferencesKey("is_male")
        val SCALE_USER_SLOT = intPreferencesKey("scale_user_slot")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync")
        val SYNC_BODY_COMP = booleanPreferencesKey("sync_body_comp")
        val SYNC_HEIGHT = booleanPreferencesKey("sync_height")
        val PAIRED_ADDRESS = stringPreferencesKey("paired_address")
        val PAIRED_NAME = stringPreferencesKey("paired_name")
        val PAIRED_PROTOCOL = stringPreferencesKey("paired_protocol")
    }

    val preferencesFlow: Flow<UserPreferences> = context.scaleSyncDataStore.data.map { prefs ->
        val unit = prefs[Keys.WEIGHT_UNIT]?.let { raw ->
            runCatching { WeightUnit.valueOf(raw) }.getOrNull()
        } ?: WeightUnit.LB
        val protocol = prefs[Keys.PAIRED_PROTOCOL]?.let { raw ->
            runCatching { ScaleProtocolType.valueOf(raw) }.getOrNull()
        }
        UserPreferences(
            weightUnit = unit,
            heightCm = prefs[Keys.HEIGHT_CM] ?: 175.0,
            heightConfigured = prefs[Keys.HEIGHT_CONFIGURED] ?: false,
            ageYears = prefs[Keys.AGE_YEARS] ?: 35,
            isMale = prefs[Keys.IS_MALE] ?: true,
            scaleUserSlot = (prefs[Keys.SCALE_USER_SLOT] ?: 1).coerceIn(1, 8),
            autoSyncEnabled = prefs[Keys.AUTO_SYNC] ?: true,
            syncBodyComposition = prefs[Keys.SYNC_BODY_COMP] ?: true,
            syncHeight = prefs[Keys.SYNC_HEIGHT] ?: false,
            pairedScaleAddress = prefs[Keys.PAIRED_ADDRESS],
            pairedScaleName = prefs[Keys.PAIRED_NAME],
            pairedProtocol = protocol,
        )
    }

    suspend fun setWeightUnit(unit: WeightUnit) {
        context.scaleSyncDataStore.edit { it[Keys.WEIGHT_UNIT] = unit.name }
    }

    suspend fun setProfile(
        heightCm: Double,
        ageYears: Int,
        isMale: Boolean,
        scaleUserSlot: Int,
    ) {
        context.scaleSyncDataStore.edit {
            it[Keys.HEIGHT_CM] = heightCm.coerceIn(90.0, 250.0)
            it[Keys.HEIGHT_CONFIGURED] = true
            it[Keys.AGE_YEARS] = ageYears.coerceIn(10, 110)
            it[Keys.IS_MALE] = isMale
            it[Keys.SCALE_USER_SLOT] = scaleUserSlot.coerceIn(1, 8)
        }
    }

    suspend fun setAutoSync(enabled: Boolean) {
        context.scaleSyncDataStore.edit { it[Keys.AUTO_SYNC] = enabled }
    }

    suspend fun setSyncBodyComposition(enabled: Boolean) {
        context.scaleSyncDataStore.edit { it[Keys.SYNC_BODY_COMP] = enabled }
    }

    suspend fun setSyncHeight(enabled: Boolean) {
        context.scaleSyncDataStore.edit { it[Keys.SYNC_HEIGHT] = enabled }
    }

    suspend fun setPairedScale(
        address: String,
        name: String?,
        protocol: ScaleProtocolType,
    ) {
        context.scaleSyncDataStore.edit {
            it[Keys.PAIRED_ADDRESS] = address
            if (!name.isNullOrBlank()) it[Keys.PAIRED_NAME] = name else it.remove(Keys.PAIRED_NAME)
            it[Keys.PAIRED_PROTOCOL] = protocol.name
        }
    }

    suspend fun clearPairedScale() {
        context.scaleSyncDataStore.edit {
            it.remove(Keys.PAIRED_ADDRESS)
            it.remove(Keys.PAIRED_NAME)
            it.remove(Keys.PAIRED_PROTOCOL)
        }
    }
}
