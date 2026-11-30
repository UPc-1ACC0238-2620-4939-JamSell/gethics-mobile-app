package com.jamsell.gethics.sanitary.data.sync

import com.jamsell.gethics.sanitary.data.CompleteSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.RegisterSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.RescheduleSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.SanitaryEventType
import com.jamsell.gethics.sanitary.data.SanitaryService
import com.jamsell.gethics.sanitary.data.SanitarySyncResponse
import com.jamsell.gethics.sanitary.data.SanitarySyncResult
import com.jamsell.gethics.sanitary.data.SanitarySyncStatus
import com.jamsell.gethics.sanitary.data.ScheduleSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.SyncSanitaryEventsRequest
import com.jamsell.gethics.sanitary.data.local.FakePendingSanitaryOperationDao
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationEntity
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationStatus
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationType
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class SanitarySyncerTest {

    private fun register(id: String, createdAt: Long = 1) = PendingSanitaryOperationEntity(
        id, PendingSanitaryOperationType.REGISTER, "animal-uuid", SanitaryEventType.TREATMENT, "2026-11-08T00:00:00", "Ivermectina", createdAt
    )

    private fun schedule(id: String, createdAt: Long = 1) = PendingSanitaryOperationEntity(
        id, PendingSanitaryOperationType.SCHEDULE, "animal-uuid", SanitaryEventType.VACCINATION, "2026-11-20", null, createdAt
    )

    private fun httpError(code: Int, message: String = "rechazado"): Response<Unit> =
        Response.error(code, """{"message":"$message"}""".toResponseBody("application/json".toMediaType()))

    private fun batchError(code: Int): Response<SanitarySyncResponse> =
        Response.error(code, """{"message":"error"}""".toResponseBody("application/json".toMediaType()))

    /** Responde 200 con un resultado por item segun el clientRequestId. */
    private fun batchOk(
        request: SyncSanitaryEventsRequest,
        status: (String) -> SanitarySyncStatus = { SanitarySyncStatus.CREATED }
    ): Response<SanitarySyncResponse> = Response.success(
        SanitarySyncResponse(request.items.map { SanitarySyncResult(it.clientRequestId, status(it.clientRequestId), null, "motivo ${it.clientRequestId}") })
    )

    /** batch responde al lote; single (por clientRequestId) responde a los endpoints uno por uno del fallback. */
    private inner class FakeService(
        val batch: (SyncSanitaryEventsRequest) -> Response<SanitarySyncResponse> = { batchOk(it) },
        val single: (String) -> Response<Unit> = { Response.success(201, Unit) }
    ) : SanitaryService {
        val batches = mutableListOf<SyncSanitaryEventsRequest>()
        val sent = mutableListOf<Any>()

        val batchedIds get() = batches.flatMap { b -> b.items.map { it.clientRequestId } }

        override suspend fun syncEvents(request: SyncSanitaryEventsRequest): Response<SanitarySyncResponse> {
            batches += request
            return batch(request)
        }

        override suspend fun registerEvent(animalId: String, request: RegisterSanitaryEventRequest): Response<Unit> {
            sent += request
            return single(request.clientRequestId)
        }

        override suspend fun scheduleEvent(animalId: String, request: ScheduleSanitaryEventRequest): Response<Unit> {
            sent += request
            return single(request.clientRequestId)
        }

        val sentIds get() = sent.map { if (it is RegisterSanitaryEventRequest) it.clientRequestId else (it as ScheduleSanitaryEventRequest).clientRequestId }

        override suspend fun rescheduleEvent(animalId: String, eventId: String, request: RescheduleSanitaryEventRequest) = error("no usado")
        override suspend fun getUpcomingEvents(days: Int) = error("no usado")
        override suspend fun getCalendar(year: Int, month: Int) = error("no usado")
        override suspend fun getClinicalHistory(animalId: String) = error("no usado")
        override suspend fun completeEvent(animalId: String, eventId: String, request: CompleteSanitaryEventRequest) = error("no usado")
        override suspend fun cancelEvent(animalId: String, eventId: String) = error("no usado")
    }

    private fun sync(dao: FakePendingSanitaryOperationDao, service: FakeService) = runBlocking { SanitarySyncer(service, dao).syncAll() }

    @Test
    fun `CREATED borra la operacion`() {
        val dao = FakePendingSanitaryOperationDao(listOf(register("a")))

        assertEquals(SyncResult.SUCCESS, sync(dao, FakeService()))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `DUPLICATE idempotente tambien borra la operacion`() {
        val dao = FakePendingSanitaryOperationDao(listOf(schedule("a")))
        val service = FakeService({ batchOk(it) { SanitarySyncStatus.DUPLICATE } })

        assertEquals(SyncResult.SUCCESS, sync(dao, service))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `IOException devuelve RETRY y deja la operacion intacta`() {
        val operation = register("a")
        val dao = FakePendingSanitaryOperationDao(listOf(operation))

        assertEquals(SyncResult.RETRY, sync(dao, FakeService({ throw IOException() })))
        assertEquals(listOf(operation), dao.rows)
    }

    @Test
    fun `500 408 y 429 son recuperables - RETRY sin tocar la cola ni caer al envio uno por uno`() {
        for (code in listOf(500, 503, 408, 429)) {
            val operation = register("a")
            val dao = FakePendingSanitaryOperationDao(listOf(operation))
            val service = FakeService({ batchError(code) })

            assertEquals("HTTP $code", SyncResult.RETRY, sync(dao, service))
            assertEquals("HTTP $code", listOf(operation), dao.rows)
            assertTrue("HTTP $code", service.sent.isEmpty())
        }
    }

    @Test
    fun `CONFLICT y REJECTED quedan FAILED con el message del backend y no bloquean a las demas`() {
        val dao = FakePendingSanitaryOperationDao(
            listOf(register("conflicto", 1), schedule("rechazada", 2), register("buena", 3))
        )
        val service = FakeService({
            batchOk(it) { id ->
                when (id) {
                    "conflicto" -> SanitarySyncStatus.CONFLICT
                    "rechazada" -> SanitarySyncStatus.REJECTED
                    else -> SanitarySyncStatus.CREATED
                }
            }
        })

        assertEquals(SyncResult.SUCCESS, sync(dao, service))
        assertEquals(listOf("conflicto", "rechazada"), dao.rows.map { it.clientRequestId })
        assertTrue(dao.rows.all { it.status == PendingSanitaryOperationStatus.FAILED })
        assertEquals("motivo conflicto", dao.rows[0].lastError)
        assertEquals("motivo rechazada", dao.rows[1].lastError)
    }

    @Test
    fun `envia toda la cola en una sola peticion en orden FIFO por createdAt`() {
        val dao = FakePendingSanitaryOperationDao(listOf(schedule("tercera", 30), register("primera", 10), register("segunda", 20)))
        val service = FakeService()

        sync(dao, service)

        assertEquals(1, service.batches.size)
        assertEquals(listOf("primera", "segunda", "tercera"), service.batchedIds)
        assertTrue(service.sent.isEmpty())
    }

    @Test
    fun `arma cada item con el campo de fecha que le corresponde y el clientRequestId guardado`() {
        val dao = FakePendingSanitaryOperationDao(listOf(register("id-registro", 1), schedule("id-programa", 2)))
        val service = FakeService()

        sync(dao, service)

        val (registro, programa) = service.batches.single().items
        assertEquals(PendingSanitaryOperationType.REGISTER, registro.kind)
        assertEquals("2026-11-08T00:00:00", registro.occurredAt)
        assertNull(registro.scheduledDate)
        assertEquals("Ivermectina", registro.description)
        assertEquals("id-registro", registro.clientRequestId)
        assertEquals(PendingSanitaryOperationType.SCHEDULE, programa.kind)
        assertNull(programa.occurredAt)
        assertEquals("2026-11-20", programa.scheduledDate)
        assertEquals("id-programa", programa.clientRequestId)
    }

    @Test
    fun `el reintento envia el MISMO clientRequestId y no duplica la operacion`() {
        val dao = FakePendingSanitaryOperationDao(listOf(register("id-fijo")))
        var online = false
        val service = FakeService({ if (online) batchOk(it) { SanitarySyncStatus.DUPLICATE } else throw IOException() })

        assertEquals(SyncResult.RETRY, sync(dao, service))
        online = true
        assertEquals(SyncResult.SUCCESS, sync(dao, service))

        assertEquals(listOf("id-fijo", "id-fijo"), service.batchedIds)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `las operaciones FAILED no se reenvian`() {
        val failed = register("vieja").copy(status = PendingSanitaryOperationStatus.FAILED, lastError = "x")
        val dao = FakePendingSanitaryOperationDao(listOf(failed))
        val service = FakeService()

        assertEquals(SyncResult.SUCCESS, sync(dao, service))
        assertTrue(service.batches.isEmpty())
        assertEquals(listOf(failed), dao.rows)
    }

    @Test
    fun `una cola vacia no llama al backend`() {
        val service = FakeService()

        assertEquals(SyncResult.SUCCESS, sync(FakePendingSanitaryOperationDao(), service))
        assertTrue(service.batches.isEmpty())
    }

    @Test
    fun `mas de 100 operaciones se envian en varios lotes`() {
        val operations = (1..101).map { register("op-$it", it.toLong()) }
        val dao = FakePendingSanitaryOperationDao(operations)
        val service = FakeService()

        assertEquals(SyncResult.SUCCESS, sync(dao, service))
        assertEquals(listOf(100, 1), service.batches.map { it.items.size })
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `una operacion sin resultado en la respuesta sigue PENDING y pide RETRY`() {
        val dao = FakePendingSanitaryOperationDao(listOf(register("a", 1), register("b", 2)))
        val service = FakeService({
            Response.success(SanitarySyncResponse(listOf(SanitarySyncResult("a", SanitarySyncStatus.CREATED, null, null))))
        })

        assertEquals(SyncResult.RETRY, sync(dao, service))
        assertEquals(listOf("b"), dao.rows.map { it.clientRequestId })
        assertEquals(PendingSanitaryOperationStatus.PENDING, dao.rows.single().status)
    }

    @Test
    fun `si el lote entero es rechazado con 4xx se reenvia operacion por operacion`() {
        for (code in listOf(400, 404, 401)) {
            val dao = FakePendingSanitaryOperationDao(listOf(register("mala", 1), schedule("buena", 2)))
            val service = FakeService({ batchError(code) }, { if (it == "mala") httpError(409, "motivo 409") else Response.success(201, Unit) })

            assertEquals("HTTP $code", SyncResult.SUCCESS, sync(dao, service))
            assertEquals("HTTP $code", listOf("mala", "buena"), service.sentIds)
            val row = dao.rows.single()
            assertEquals("HTTP $code", "mala", row.clientRequestId)
            assertEquals("HTTP $code", PendingSanitaryOperationStatus.FAILED, row.status)
            assertEquals("HTTP $code", "motivo 409", row.lastError)
        }
    }

    @Test
    fun `el envio uno por uno corta con RETRY ante un error recuperable`() {
        val operation = register("a")
        val dao = FakePendingSanitaryOperationDao(listOf(operation))
        val service = FakeService({ batchError(404) }, { httpError(503) })

        assertEquals(SyncResult.RETRY, sync(dao, service))
        assertEquals(listOf(operation), dao.rows)
    }
}