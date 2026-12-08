package com.inktone.data.sync

import com.inktone.domain.model.SyncActivityEvent
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.service.SyncFailureReason
import kotlinx.serialization.Serializable

const val ACTIVITY_LOG_FILE_NAME = "activity-log.json"

/** Plafond du journal (tâche 11.8 : « 5 à 10 derniers événements »). */
const val ACTIVITY_LOG_MAX_EVENTS = 10

@Serializable
data class ActivityLogPayload(val events: List<SyncActivityEventDto> = emptyList())

@Serializable
data class SyncActivityEventDto(
    val id: String,
    val type: String,
    val occurredAt: Long,
    val failureReason: String? = null,
    val count: Int = 0,
)

fun SyncActivityEvent.toDto(): SyncActivityEventDto =
    SyncActivityEventDto(id, type.name, occurredAt, failureReason?.name, count)

// Les événements écrits par une version antérieure portaient une phrase française, ignorée ici.
fun SyncActivityEventDto.toDomain(): SyncActivityEvent = SyncActivityEvent(
    id = id,
    type = runCatching { SyncActivityEventType.valueOf(type) }.getOrDefault(SyncActivityEventType.SUCCESS),
    occurredAt = occurredAt,
    failureReason = failureReason?.let { name -> SyncFailureReason.entries.firstOrNull { it.name == name } },
    count = count,
)
