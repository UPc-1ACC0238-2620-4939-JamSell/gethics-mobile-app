package com.jamsell.gethics.sanitary.data

import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationType

/**
 * US-40. Item del lote offline (POST api/v1/sanitary-events/sync). kind = REGISTER usa occurredAt (yyyy-MM-ddTHH:mm:ss);
 * kind = SCHEDULE usa scheduledDate (yyyy-MM-dd). El campo que no corresponde va en null (Gson no lo envia).
 */
data class SyncSanitaryOperationRequest(
    val kind: PendingSanitaryOperationType,
    val animalId: String,
    val type: SanitaryEventType,
    val occurredAt: String?,
    val scheduledDate: String?,
    val description: String?,
    val clientRequestId: String
)

/** Lote completo: el backend acepta de 1 a 100 items. */
data class SyncSanitaryEventsRequest(val items: List<SyncSanitaryOperationRequest>)

/** Resultado por item: el backend responde 200 aunque algun item falle; el detalle esta en cada resultado. */
enum class SanitarySyncStatus { CREATED, DUPLICATE, CONFLICT, REJECTED }

data class SanitarySyncResult(
    val clientRequestId: String,
    val status: SanitarySyncStatus,
    val eventId: String?,
    val message: String?
)

data class SanitarySyncResponse(val results: List<SanitarySyncResult>)