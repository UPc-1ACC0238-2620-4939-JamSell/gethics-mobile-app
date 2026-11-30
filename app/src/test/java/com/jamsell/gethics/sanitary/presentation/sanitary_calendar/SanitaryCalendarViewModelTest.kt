package com.jamsell.gethics.sanitary.presentation.sanitary_calendar

import com.jamsell.gethics.sanitary.data.CompleteSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.RegisterSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.RescheduleSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.SanitaryCalendarResponse
import com.jamsell.gethics.sanitary.data.SanitaryEventType
import com.jamsell.gethics.sanitary.data.SanitaryService
import com.jamsell.gethics.sanitary.data.SanitarySyncResponse
import com.jamsell.gethics.sanitary.data.SanitarySyncResult
import com.jamsell.gethics.sanitary.data.SanitarySyncStatus
import com.jamsell.gethics.sanitary.data.ScheduleSanitaryEventRequest
import com.jamsell.gethics.sanitary.data.ScheduledEventDto
import com.jamsell.gethics.sanitary.data.SyncSanitaryEventsRequest
import com.jamsell.gethics.sanitary.data.local.FakePendingSanitaryOperationDao
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationEntity
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationStatus
import com.jamsell.gethics.sanitary.data.local.PendingSanitaryOperationType
import com.jamsell.gethics.sanitary.data.repository.SanitaryRepository
import com.jamsell.gethics.sanitary.data.sync.SanitarySyncer
import com.jamsell.gethics.sanitary.presentation.register_event.FUTURE_DATE_ERROR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class SanitaryCalendarViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun clockAt(instant: String) = Clock.fixed(Instant.parse(instant), ZoneId.of("America/Lima"))

    private fun event(id: String, date: String) =
        ScheduledEventDto(id, "animal-uuid", SanitaryEventType.CHECKUP, date, null, "SCHEDULED")

    /** Devuelve un evento por mes pedido (id = "año-mes"); delayMs permite simular respuestas lentas. */
    private class FakeService(
        val delayMs: (YearMonth) -> Long = { 0 },
        val completeResponse: () -> Response<Unit> = { Response.success(Unit) },
        val cancelResponse: () -> Response<Unit> = { Response.success(Unit) },
        val rescheduleResponse: suspend () -> Response<Unit> = { Response.success(Unit) },
        val syncResponse: suspend (SyncSanitaryEventsRequest) -> Response<SanitarySyncResponse> = { error("no usado") },
        val events: (YearMonth) -> List<ScheduledEventDto>
    ) : SanitaryService {
        override suspend fun getUpcomingEvents(days: Int) = error("no usado")

        val requested = mutableListOf<YearMonth>()
        val completed = mutableListOf<Triple<String, String, CompleteSanitaryEventRequest>>()
        val cancelled = mutableListOf<Pair<String, String>>()
        val rescheduled = mutableListOf<Triple<String, String, RescheduleSanitaryEventRequest>>()

        override suspend fun rescheduleEvent(animalId: String, eventId: String, request: RescheduleSanitaryEventRequest): Response<Unit> {
            rescheduled += Triple(animalId, eventId, request)
            return rescheduleResponse()
        }

        override suspend fun syncEvents(request: SyncSanitaryEventsRequest) = syncResponse(request)

        override suspend fun cancelEvent(animalId: String, eventId: String): Response<Unit> {
            cancelled += animalId to eventId
            return cancelResponse()
        }

        override suspend fun completeEvent(animalId: String, eventId: String, request: CompleteSanitaryEventRequest): Response<Unit> {
            completed += Triple(animalId, eventId, request)
            return completeResponse()
        }

        override suspend fun scheduleEvent(animalId: String, request: ScheduleSanitaryEventRequest) = error("no usado")

        override suspend fun getCalendar(year: Int, month: Int): Response<SanitaryCalendarResponse> {
            val period = YearMonth.of(year, month)
            requested += period
            delay(delayMs(period))
            return Response.success(SanitaryCalendarResponse(year, month, events(period), null))
        }

        override suspend fun registerEvent(animalId: String, request: RegisterSanitaryEventRequest) = error("no usado")

        override suspend fun getClinicalHistory(animalId: String) = error("no usado")
    }

    @Test
    fun `al iniciar carga el mes actual`() = runTest(dispatcher) {
        // 2026-10-05 00:27 UTC = 2026-10-04 en Lima -> octubre
        val service = FakeService { listOf(event("$it", "2026-10-15")) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-05T00:27:00Z"))
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 10), viewModel.selectedMonth.value)
        assertEquals(listOf(YearMonth.of(2026, 10)), service.requested)
        assertEquals(listOf("2026-10"), viewModel.state.value.data?.map { it.id })
        assertFalse(viewModel.state.value.isLoading)
    }

    @Test
    fun `diciembre 2026 nextMonth pide enero 2027`() = runTest(dispatcher) {
        val service = FakeService { emptyList() }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-12-15T12:00:00Z"))
        advanceUntilIdle()

        viewModel.nextMonth()
        advanceUntilIdle()

        assertEquals(YearMonth.of(2027, 1), viewModel.selectedMonth.value)
        assertEquals(YearMonth.of(2027, 1), service.requested.last())
    }

    @Test
    fun `enero 2027 previousMonth pide diciembre 2026`() = runTest(dispatcher) {
        val service = FakeService { emptyList() }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2027-01-15T12:00:00Z"))
        advanceUntilIdle()

        viewModel.previousMonth()
        advanceUntilIdle()

        assertEquals(YearMonth.of(2026, 12), viewModel.selectedMonth.value)
        assertEquals(YearMonth.of(2026, 12), service.requested.last())
    }

    @Test
    fun `respuesta vacia sin message deja el mensaje vacio para el fallback de la pantalla`() = runTest(dispatcher) {
        val service = FakeService { emptyList() } // message null -> la pantalla resuelve el fallback
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-11-10T12:00:00Z"))
        advanceUntilIdle()

        assertEquals(emptyList<ScheduledEventDto>(), viewModel.state.value.data)
        assertEquals("", viewModel.state.value.message)
    }

    @Test
    fun `cambio rapido de mes conserva la respuesta mas reciente`() = runTest(dispatcher) {
        // octubre tarda mucho, noviembre responde enseguida: sin cancelar, octubre pisaria a noviembre
        val october = YearMonth.of(2026, 10)
        val service = FakeService(delayMs = { if (it == october) 5_000 else 10 }) { listOf(event("$it", "${it}-01")) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-10T12:00:00Z"))
        runCurrent() // la peticion de octubre ya esta en curso

        viewModel.nextMonth()
        advanceUntilIdle()

        assertEquals(listOf(october, YearMonth.of(2026, 11)), service.requested)
        assertEquals(YearMonth.of(2026, 11), viewModel.selectedMonth.value)
        assertEquals(listOf("2026-11"), viewModel.state.value.data?.map { it.id })
    }

    // ---------------- US13: registrar como aplicada ----------------

    private val vaccination = ScheduledEventDto(
        "evento-uuid", "animal-uuid", SanitaryEventType.VACCINATION, "2026-10-07", "Aftosa", "SCHEDULED"
    )

    @Test
    fun `registrar vacuna como aplicada envia animalId eventId y fecha y recarga el mes`() = runTest(dispatcher) {
        val service = FakeService { listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.completeVaccination(vaccination, LocalDate.of(2026, 10, 4))
        assertTrue(viewModel.completing.value)
        advanceUntilIdle()

        assertEquals(1, service.completed.size)
        val (animalId, eventId, request) = service.completed.single()
        assertEquals("animal-uuid", animalId)
        assertEquals("evento-uuid", eventId)
        assertEquals("2026-10-04T00:00:00", request.occurredAt)
        assertEquals(null, request.description)
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 10)), service.requested) // recarga
        assertFalse(viewModel.completing.value)
        assertEquals("", viewModel.actionMessage.value)
    }

    @Test
    fun `fecha de aplicacion futura muestra el mensaje y no llama al backend`() = runTest(dispatcher) {
        val service = FakeService { listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.completeVaccination(vaccination, LocalDate.of(2026, 10, 5))
        advanceUntilIdle()

        assertEquals(FUTURE_DATE_ERROR, viewModel.actionMessage.value)
        assertTrue(service.completed.isEmpty())
        assertEquals(listOf(YearMonth.of(2026, 10)), service.requested) // sin recarga
    }

    @Test
    fun `error del backend al completar expone el message y no recarga`() = runTest(dispatcher) {
        val message = "Solo un evento programado (SCHEDULED) puede registrarse como aplicado."
        val service = FakeService(
            completeResponse = { Response.error(409, """{"message":"$message"}""".toResponseBody("application/json".toMediaType())) }
        ) { listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.completeVaccination(vaccination, LocalDate.of(2026, 10, 4))
        advanceUntilIdle()

        assertEquals(message, viewModel.actionMessage.value)
        assertEquals(listOf(YearMonth.of(2026, 10)), service.requested)
        assertFalse(viewModel.completing.value)
    }

    // ---------------- US33: cancelar evento ----------------

    @Test
    fun `cancelar evento envia animalId y eventId y recarga el mes con la respuesta del backend`() = runTest(dispatcher) {
        var cancelled = false
        // tras cancelar, el backend ya no devuelve el evento: la lista sale del servidor, no de un estado local
        val service = FakeService { if (cancelled) emptyList() else listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.cancelEvent(vaccination)
        assertTrue(viewModel.cancelling.value)
        cancelled = true
        advanceUntilIdle()

        assertEquals(listOf("animal-uuid" to "evento-uuid"), service.cancelled)
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 10)), service.requested) // recarga
        assertEquals(emptyList<ScheduledEventDto>(), viewModel.state.value.data)
        assertFalse(viewModel.cancelling.value)
        assertEquals("", viewModel.actionMessage.value)
    }

    @Test
    fun `error del backend al cancelar expone el message y no recarga`() = runTest(dispatcher) {
        val message = "El evento no esta programado."
        val service = FakeService(
            cancelResponse = { Response.error(409, """{"message":"$message"}""".toResponseBody("application/json".toMediaType())) }
        ) { listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.cancelEvent(vaccination)
        advanceUntilIdle()

        assertEquals(message, viewModel.actionMessage.value)
        assertEquals(listOf(YearMonth.of(2026, 10)), service.requested)
        assertEquals(listOf(vaccination), viewModel.state.value.data) // sigue pendiente
        assertFalse(viewModel.cancelling.value)
    }

    @Test
    fun `toques repetidos durante la cancelacion envian una sola peticion`() = runTest(dispatcher) {
        val service = FakeService { listOf(vaccination) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.cancelEvent(vaccination)
        viewModel.cancelEvent(vaccination)
        advanceUntilIdle()

        assertEquals(1, service.cancelled.size)
    }

    // ---------------- US47: reprogramar ----------------

    private val pending = ScheduledEventDto("evento-uuid", "animal-uuid", SanitaryEventType.CHECKUP, "2026-10-07", "Control", "SCHEDULED")

    @Test
    fun `reprogramar envia la nueva fecha y notas, cierra el dialogo y recarga el mes`() = runTest(dispatcher) {
        val service = FakeService { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()
        var closed = false

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 20), "  Control de peso ") { closed = true }
        assertTrue(viewModel.rescheduling.value)
        advanceUntilIdle()

        val (animalId, eventId, request) = service.rescheduled.single()
        assertEquals("animal-uuid", animalId)
        assertEquals("evento-uuid", eventId)
        assertEquals(RescheduleSanitaryEventRequest("2026-10-20", "Control de peso"), request)
        assertTrue(closed)
        assertFalse(viewModel.rescheduling.value)
        assertEquals(null, viewModel.rescheduleError.value)
        assertEquals(2, service.requested.size) // carga inicial + recarga tras reprogramar
    }

    @Test
    fun `notas vacias se envian como null para conservar las actuales`() = runTest(dispatcher) {
        val service = FakeService { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 4), "   ") {}
        advanceUntilIdle()

        assertEquals(RescheduleSanitaryEventRequest("2026-10-04", null), service.rescheduled.single().third)
    }

    @Test
    fun `una fecha anterior a hoy no llama al backend y deja el error en el dialogo`() = runTest(dispatcher) {
        val service = FakeService { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()
        var closed = false

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 3), "x") { closed = true }
        advanceUntilIdle()

        assertTrue(service.rescheduled.isEmpty())
        assertEquals(RescheduleError.PastDate, viewModel.rescheduleError.value)
        assertFalse(closed)
    }

    @Test
    fun `error del backend mantiene el dialogo abierto con su mensaje y no recarga`() = runTest(dispatcher) {
        val body = """{"message":"Solo un evento programado (SCHEDULED) puede reprogramarse."}""".toResponseBody("application/json".toMediaType())
        val service = FakeService(rescheduleResponse = { Response.error(409, body) }) { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()
        var closed = false

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 20), "") { closed = true }
        advanceUntilIdle()

        assertEquals(RescheduleError.Server("Solo un evento programado (SCHEDULED) puede reprogramarse."), viewModel.rescheduleError.value)
        assertFalse(closed)
        assertFalse(viewModel.rescheduling.value)
        assertEquals(1, service.requested.size)
    }

    @Test
    fun `sin conexion muestra el error de conexion`() = runTest(dispatcher) {
        val service = FakeService(rescheduleResponse = { throw java.io.IOException("sin red") }) { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 20), "") {}
        advanceUntilIdle()

        assertEquals(RescheduleError.Server(com.jamsell.gethics.sanitary.data.repository.CONNECTION_ERROR), viewModel.rescheduleError.value)
    }

    @Test
    fun `mientras reprograma ignora un segundo toque y clearRescheduleError limpia el error`() = runTest(dispatcher) {
        val service = FakeService(rescheduleResponse = { delay(1_000); Response.success(Unit) }) { listOf(pending) }
        val viewModel = SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"))
        advanceUntilIdle()

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 20), "") {}
        runCurrent()
        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 21), "") {}
        advanceUntilIdle()
        assertEquals(1, service.rescheduled.size)

        viewModel.rescheduleEvent(pending, LocalDate.of(2026, 10, 1), "") {}
        assertEquals(RescheduleError.PastDate, viewModel.rescheduleError.value)
        viewModel.clearRescheduleError()
        assertEquals(null, viewModel.rescheduleError.value)
    }

    // ---------------- US-40: reintentar sincronizacion ----------------

    private fun queued(id: String, status: PendingSanitaryOperationStatus = PendingSanitaryOperationStatus.PENDING) =
        PendingSanitaryOperationEntity(
            id, PendingSanitaryOperationType.REGISTER, "animal-uuid", SanitaryEventType.CHECKUP,
            "2026-10-04T00:00:00", null, 1L, status,
            if (status == PendingSanitaryOperationStatus.FAILED) "Rechazado" else null
        )

    private fun syncResult(id: String, status: SanitarySyncStatus, message: String? = null) =
        Response.success(SanitarySyncResponse(listOf(SanitarySyncResult(id, status, null, message))))

    private fun syncViewModel(service: FakeService, dao: FakePendingSanitaryOperationDao) =
        SanitaryCalendarViewModel(SanitaryRepository(service), clockAt("2026-10-04T15:00:00Z"), dao, SanitarySyncer(service, dao))

    @Test
    fun `la cola muestra cuantas operaciones estan pendientes y cuantas con error`() = runTest(dispatcher) {
        val dao = FakePendingSanitaryOperationDao()
        dao.insert(queued("a"))
        dao.insert(queued("b"))
        dao.insert(queued("c", PendingSanitaryOperationStatus.FAILED))
        val viewModel = syncViewModel(FakeService { emptyList() }, dao)
        advanceUntilIdle()

        assertEquals(SyncQueueState(pending = 2, failed = 1), viewModel.syncQueue.value)
    }

    @Test
    fun `reintentar con exito vacia la cola, avisa y recarga el mes`() = runTest(dispatcher) {
        val dao = FakePendingSanitaryOperationDao()
        dao.insert(queued("a", PendingSanitaryOperationStatus.FAILED))
        val service = FakeService(syncResponse = { syncResult("a", SanitarySyncStatus.CREATED) }) { emptyList() }
        val viewModel = syncViewModel(service, dao)
        advanceUntilIdle()

        viewModel.retrySync()
        assertTrue(viewModel.syncing.value)
        advanceUntilIdle()

        assertFalse(viewModel.syncing.value)
        assertEquals(SyncMessage.Done, viewModel.syncMessage.value)
        assertEquals(SyncQueueState(), viewModel.syncQueue.value)
        assertEquals(2, service.requested.size) // carga inicial + recarga tras sincronizar
    }

    @Test
    fun `reintentar sin red avisa y deja los eventos intactos en la cola`() = runTest(dispatcher) {
        val dao = FakePendingSanitaryOperationDao()
        dao.insert(queued("a", PendingSanitaryOperationStatus.FAILED))
        val service = FakeService(syncResponse = { throw java.io.IOException("sin red") }) { emptyList() }
        val viewModel = syncViewModel(service, dao)
        advanceUntilIdle()

        viewModel.retrySync()
        advanceUntilIdle()

        assertEquals(SyncMessage.NetworkError, viewModel.syncMessage.value)
        assertEquals(1, viewModel.syncQueue.value.total) // nada se perdio
        assertFalse(viewModel.syncing.value)
        assertEquals(1, service.requested.size) // sin recarga
    }

    @Test
    fun `si el servidor rechaza la operacion queda con error y se informa cuantas`() = runTest(dispatcher) {
        val dao = FakePendingSanitaryOperationDao()
        dao.insert(queued("a", PendingSanitaryOperationStatus.FAILED))
        val service = FakeService(syncResponse = { syncResult("a", SanitarySyncStatus.REJECTED, "Animal no encontrado") }) { emptyList() }
        val viewModel = syncViewModel(service, dao)
        advanceUntilIdle()

        viewModel.retrySync()
        advanceUntilIdle()

        assertEquals(SyncMessage.Rejected(1), viewModel.syncMessage.value)
        assertEquals(SyncQueueState(pending = 0, failed = 1), viewModel.syncQueue.value)
    }

    @Test
    fun `un segundo toque durante la sincronizacion envia un solo lote`() = runTest(dispatcher) {
        val dao = FakePendingSanitaryOperationDao()
        dao.insert(queued("a", PendingSanitaryOperationStatus.FAILED))
        var calls = 0
        val service = FakeService(syncResponse = { calls++; delay(1_000); syncResult("a", SanitarySyncStatus.CREATED) }) { emptyList() }
        val viewModel = syncViewModel(service, dao)
        advanceUntilIdle()

        viewModel.retrySync()
        runCurrent()
        viewModel.retrySync()
        advanceUntilIdle()

        assertEquals(1, calls)
    }
}