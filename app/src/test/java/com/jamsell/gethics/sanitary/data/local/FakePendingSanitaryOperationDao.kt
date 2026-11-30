package com.jamsell.gethics.sanitary.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Cola offline en memoria con la misma semantica que el DAO de Room (lo verifica PendingSanitaryOperationDaoTest). */
class FakePendingSanitaryOperationDao(initial: List<PendingSanitaryOperationEntity> = emptyList()) : PendingSanitaryOperationDao {
    val rows = initial.toMutableList()

    private val changes = MutableStateFlow(0)

    private fun changed() {
        changes.value += 1
    }

    override suspend fun insert(operation: PendingSanitaryOperationEntity) {
        check(rows.none { it.clientRequestId == operation.clientRequestId }) { "clientRequestId repetido" } // ABORT
        rows += operation
        changed()
    }

    override suspend fun getPending() = rows.filter { it.status == PendingSanitaryOperationStatus.PENDING }.sortedBy { it.createdAt }

    override suspend fun delete(clientRequestId: String) {
        rows.removeAll { it.clientRequestId == clientRequestId }
        changed()
    }

    override suspend fun markFailed(clientRequestId: String, message: String) {
        rows.replaceAll {
            if (it.clientRequestId == clientRequestId) it.copy(status = PendingSanitaryOperationStatus.FAILED, lastError = message) else it
        }
        changed()
    }

    override fun observeAll(): Flow<List<PendingSanitaryOperationEntity>> = changes.map { rows.sortedBy { it.createdAt } }

    override suspend fun retryFailed() {
        rows.replaceAll {
            if (it.status == PendingSanitaryOperationStatus.FAILED) {
                it.copy(status = PendingSanitaryOperationStatus.PENDING, lastError = null)
            } else {
                it
            }
        }
        changed()
    }
}