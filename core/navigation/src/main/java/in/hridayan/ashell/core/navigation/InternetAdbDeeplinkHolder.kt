package `in`.hridayan.ashell.core.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/** Deep-link invite fragment payload tagged with a monotonic [eventId] so repeated opens still trigger. */
data class InviteDeeplinkPayload(
    val eventId: Long,
    val fragment: String
)

/** Holds a pending Internet ADB invite fragment (`#...`) delivered via app link or custom URI scheme. */
object InternetAdbDeeplinkHolder {
    private val nextEventId = AtomicLong(1L)
    private val _pendingInvite = MutableStateFlow<InviteDeeplinkPayload?>(null)
    val pendingInvite: StateFlow<InviteDeeplinkPayload?> = _pendingInvite.asStateFlow()

    fun emitInviteFragment(fragment: String) {
        val cleaned = fragment.trim()
        if (cleaned.isNotEmpty()) {
            _pendingInvite.value = InviteDeeplinkPayload(
                eventId = nextEventId.getAndIncrement(),
                fragment = cleaned
            )
        }
    }

    fun consumeInvite(eventId: Long? = null): InviteDeeplinkPayload? {
        val current = _pendingInvite.value ?: return null
        if (eventId != null && current.eventId != eventId) return null
        _pendingInvite.value = null
        return current
    }
}
