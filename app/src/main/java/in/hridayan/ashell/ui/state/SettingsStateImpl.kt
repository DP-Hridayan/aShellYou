package `in`.hridayan.ashell.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.common.settings.SettingsState
import `in`.hridayan.ashell.settings.presentation.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.distinctUntilChanged

class SettingsStateImpl internal constructor(private val vm: SettingsViewModel) : SettingsState {

    @Composable
    @Suppress("UNCHECKED_CAST")
    override operator fun <T> get(key: SettingsKeys<T>): T {
        val initial = currentPreferenceValue(key)
        return when (key.defaultValue) {
            is Boolean -> {
                val flow = remember(key) {
                    vm.getBoolean(key as SettingsKeys<Boolean>).distinctUntilChanged()
                }
                flow.collectAsState(initial = initial as Boolean).value as T
            }

            is Int -> {
                val flow = remember(key) {
                    vm.getInt(key as SettingsKeys<Int>).distinctUntilChanged()
                }
                flow.collectAsState(initial = initial as Int).value as T
            }

            is Float -> {
                val flow = remember(key) {
                    vm.getFloat(key as SettingsKeys<Float>).distinctUntilChanged()
                }
                flow.collectAsState(initial = initial as Float).value as T
            }

            is String -> {
                val flow = remember(key) {
                    vm.getString(key as SettingsKeys<String>).distinctUntilChanged()
                }
                flow.collectAsState(initial = initial as String).value as T
            }

            else -> error("Unsupported settings key type: ${key.name}")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> preferenceKeyFor(key: SettingsKeys<T>): Preferences.Key<T> =
        when (key.defaultValue) {
            is Boolean -> booleanPreferencesKey(key.name)
            is Int -> intPreferencesKey(key.name)
            is Float -> floatPreferencesKey(key.name)
            is String -> stringPreferencesKey(key.name)
            else -> error("Unsupported settings key type: ${key.name}")
        } as Preferences.Key<T>

    private fun <T> currentPreferenceValue(key: SettingsKeys<T>): T =
        vm.preferences.value[preferenceKeyFor(key)] ?: key.defaultValue

    @Suppress("UNCHECKED_CAST")
    override fun <T> set(key: SettingsKeys<T>, value: T) {
        when (key.defaultValue) {
            is Boolean -> vm.setBoolean(key as SettingsKeys<Boolean>, value as Boolean)
            is Int -> vm.setInt(key as SettingsKeys<Int>, value as Int)
            is Float -> vm.setFloat(key as SettingsKeys<Float>, value as Float)
            is String -> vm.setString(key as SettingsKeys<String>, value as String)
            else -> error("Unsupported settings key type: ${key.name}")
        }
    }
}
