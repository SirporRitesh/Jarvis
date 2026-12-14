package tv.aura.launcher.config

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.configStore by preferencesDataStore(
    name = "launcher",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
private val CONFIG = stringPreferencesKey("config")

class ConfigRepository(context: Context) {
    private val store = context.applicationContext.configStore

    val config: Flow<LauncherConfig> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { decodeConfig(it[CONFIG]) }
        .distinctUntilChanged()

    suspend fun update(transform: (LauncherConfig) -> LauncherConfig) {
        try {
            store.edit { it[CONFIG] = encodeConfig(transform(decodeConfig(it[CONFIG]))) }
        } catch (e: IOException) {
            Log.w("Aura", "could not save settings", e)
        }
    }
}
