package moe.antimony.hoshi.features.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class UpdateSettings(
    val autoCheckUpdates: Boolean = true,
)

private val Context.updateSettingsDataStore by preferencesDataStore(name = "update-settings")

fun Context.updateSettingsRepository(): UpdateSettingsRepository =
    UpdateSettingsRepository(updateSettingsDataStore)

class UpdateSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<UpdateSettings> = dataStore.data.map { it.toUpdateSettings() }

    suspend fun update(transform: (UpdateSettings) -> UpdateSettings) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_CHECK_UPDATES] = transform(preferences.toUpdateSettings()).autoCheckUpdates
        }
    }

    private fun Preferences.toUpdateSettings() =
        UpdateSettings(autoCheckUpdates = this[KEY_AUTO_CHECK_UPDATES] ?: true)

    companion object {
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("autoCheckUpdates")
    }
}
