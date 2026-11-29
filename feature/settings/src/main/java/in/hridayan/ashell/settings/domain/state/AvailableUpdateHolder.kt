package `in`.hridayan.ashell.settings.domain.state

import `in`.hridayan.ashell.settings.domain.model.GithubRelease
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the latest discovered app release across activity and navigation scopes.
 */
@Singleton
class AvailableUpdateHolder @Inject constructor() {
    private val _availableUpdate = MutableStateFlow<GithubRelease?>(null)
    val availableUpdate: StateFlow<GithubRelease?> = _availableUpdate.asStateFlow()

    fun setAvailableUpdate(release: GithubRelease?) {
        _availableUpdate.value = release
    }

    fun clear() {
        _availableUpdate.value = null
    }
}
