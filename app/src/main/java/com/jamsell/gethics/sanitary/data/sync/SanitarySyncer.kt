package com.jamsell.gethics.sanitary.data.sync

import com.jamsell.gethics.sanitary.data.SanitarySyncResult
import com.jamsell.gethics.sanitary.data.SanitarySyncStatus
import com.jamsell.gethics.sanitary.data.SanitaryService
import com.jamsell.gethics.sanitary.data.SyncSanitaryEventsRequest
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationDao
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationEntity
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationType
import com.jamsell.gethics.sanitary.data.local.toRegisterRequest
import com.jamsell.gethics.sanitary.data.local.toScheduleRequest
import com.jamsell.gethics.sanitary.data.local.toSyncItem
import com.jamsell.gethics.shared.data.remote.errorMessage
import retrofit2.Response
import java.io.IOException

/** SUCCESS: no queda nada que reintentar (todo enviado o solo FAILED). RETRY: hay que volver a intentarlo mas tarde. */
enum class SyncResult { SUCCESS, RETRY }

/** Maximo de items por lote que acepta el backend. */
private const val MAX_BATCH = 100
private const val REJECTED_MESSAGE = "El servidor no acepto el registro"

/**
 * US35 + US-40: envia la cola offline de sanidad, sin dependencias de Android (SanitarySyncWorker solo lo invoca).
 * Cada operacion viaja con SU clientRequestId guardado, nunca uno nuevo: el backend responde DUPLICATE si un intento
 * anterior ya habia llegado.
 *
 * Primero envia la cola en lotes de hasta 100 (POST sanitary-events/sync), en orden FIFO:
 * - CREATED / DUPLICATE: se borra la fila.
 * - CONFLICT / REJECTED: FAILED con el message del backend; una invalida no bloquea las demas.
 * - Sin resultado para una operacion: se queda PENDING y se devuelve RETRY.
 * - IOException, 408, 429, 5xx: la cola queda intacta y se corta con RETRY.
 * - Otro 4xx sobre el lote entero (p. ej. 404 de un backend sin el endpoint, o 401): se reenvia ese lote operacion
 *   por operacion con los endpoints originales de US35, que decide por cada una.
 */
class SanitarySyncer(
    private val service: SanitaryService,
    private val dao: PendingSanitaryOperationDao
) {
    suspend fun syncAll(): SyncResult {
        for (batch in dao.getPending().chunked(MAX_BATCH)) { // FIFO
            val result = syncBatch(batch) ?: syncOneByOne(batch)
            if (result == SyncResult.RETRY) return SyncResult.RETRY
        }
        return SyncResult.SUCCESS
    }

    /** null = el lote entero fue rechazado con un 4xx y debe reenviarse operacion por operacion. */
    private suspend fun syncBatch(batch: List<PendingSanitaryOperationEntity>): SyncResult? {
        val response = try {
            service.syncEvents(SyncSanitaryEventsRequest(batch.map { it.toSyncItem() }))
        } catch (e: IOException) {
            return SyncResult.RETRY
        }
        val body = response.body()
        return when {
            response.isSuccessful && body != null ->
                if (applyResults(batch, body.results)) SyncResult.SUCCESS else SyncResult.RETRY
            response.isSuccessful || isRetryable(response.code()) -> SyncResult.RETRY
            else -> null
        }
    }

    /** Devuelve false si alguna operacion del lote quedo sin resultado (sigue PENDING). */
    private suspend fun applyResults(batch: List<PendingSanitaryOperationEntity>, results: List<SanitarySyncResult>): Boolean {
        val byId = results.associateBy { it.clientRequestId }
        var allResolved = true
        for (operation in batch) {
            val result = byId[operation.clientRequestId]
            when (result?.status) {
                SanitarySyncStatus.CREATED, SanitarySyncStatus.DUPLICATE -> dao.delete(operation.clientRequestId)
                SanitarySyncStatus.CONFLICT, SanitarySyncStatus.REJECTED ->
                    dao.markFailed(operation.clientRequestId, result?.message ?: REJECTED_MESSAGE)
                null -> allResolved = false
            }
        }
        return allResolved
    }

    private suspend fun syncOneByOne(operations: List<PendingSanitaryOperationEntity>): SyncResult {
        for (operation in operations) {
            val response = try {
                send(operation)
            } catch (e: IOException) {
                return SyncResult.RETRY
            }
            when {
                response.isSuccessful -> dao.delete(operation.clientRequestId)
                isRetryable(response.code()) -> return SyncResult.RETRY
                else -> dao.markFailed(operation.clientRequestId, response.errorMessage())
            }
        }
        return SyncResult.SUCCESS
    }

    private suspend fun send(operation: PendingSanitaryOperationEntity): Response<Unit> = when (operation.operation) {
        PendingSanitaryOperationType.REGISTER -> service.registerEvent(operation.animalId, operation.toRegisterRequest())
        PendingSanitaryOperationType.SCHEDULE -> service.scheduleEvent(operation.animalId, operation.toScheduleRequest())
    }

    private fun isRetryable(code: Int) = code == 408 || code == 429 || code >= 500
}