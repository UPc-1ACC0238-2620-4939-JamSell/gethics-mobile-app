package com.jamsell.gethics.livestock.presentation.animal_detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Agriculture
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Female
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Male
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.jamsell.gethics.livestock.presentation.localizedMessage
import com.jamsell.gethics.livestock.presentation.qrBitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.jamsell.gethics.shared.ui.components.GethicsTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.jamsell.gethics.R
import com.jamsell.gethics.livestock.domain.model.Animal
import com.jamsell.gethics.livestock.domain.model.AnimalSex
import com.jamsell.gethics.livestock.domain.model.AnimalStatus
import com.jamsell.gethics.livestock.presentation.NO_DATA
import com.jamsell.gethics.livestock.presentation.ageText
import com.jamsell.gethics.livestock.presentation.animalStatusText
import com.jamsell.gethics.livestock.presentation.formatAge
import com.jamsell.gethics.livestock.presentation.sexLabel
import com.jamsell.gethics.livestock.presentation.formatBirthDate
import com.jamsell.gethics.livestock.presentation.sexText
import com.jamsell.gethics.livestock.presentation.summaryText
import com.jamsell.gethics.livestock.presentation.animal_list.formatWeight
import com.jamsell.gethics.shared.ui.components.AlertBanner
import com.jamsell.gethics.shared.ui.OnNetworkAvailable
import com.jamsell.gethics.livestock.presentation.offlineBannerText
import com.jamsell.gethics.shared.ui.components.ErrorMessage
import com.jamsell.gethics.shared.ui.components.GethicsButton
import com.jamsell.gethics.shared.ui.components.GethicsLogoMark
import com.jamsell.gethics.shared.ui.components.LoadingBox
import com.jamsell.gethics.shared.ui.theme.FigmaLineHeight
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.glide.GlideImage
import java.time.LocalDate

// Lenguaje visual de la ficha del animal (pestana "Informacion") del Figma. Colores locales, como en US14: el theme global no cambia.
// Limitaciones: el Figma muestra estado de salud ("Saludable"), sensor, potrero, ubicacion, dieta y las pestanas Salud y
// Vacunas; el backend de Livestock aun no tiene esos datos (la ubicacion necesita un GET de granja por id), asi que no se
// muestran. El historial clinico y los eventos sanitarios siguen accesibles con los botones de abajo. Roboto en lugar de Montserrat.
private val PageBackground = Color(0xFFFAF7F4)
private val TextPrimary = Color(0xFF141D16)
private val TextSecondary = Color(0xFF5D665F)
private val Divider = Color(0xFFE6DFDA)
private val Accent = Color(0xFF733336)
private val IconBackground = Color(0xFFF3E7E2)
private val HeroBackground = Color(0xFFE8F3E8)

private val HeroHeight = 220.dp
private val SummaryOverlap = 44.dp

private val SummaryLineStyle = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp, lineHeightStyle = FigmaLineHeight, color = TextSecondary)
private val TagStyle = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp, lineHeightStyle = FigmaLineHeight, color = TextPrimary)
private val SectionLabelStyle = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp, lineHeightStyle = FigmaLineHeight, color = TextSecondary)
private val SectionTitleStyle = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp, lineHeightStyle = FigmaLineHeight, color = TextPrimary)
private val TileLabelStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp, lineHeightStyle = FigmaLineHeight, color = TextSecondary)
private val TileValueStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, lineHeightStyle = FigmaLineHeight, color = TextPrimary)

/** "HOLSTEIN · HEMBRA · 4 AÑOS": solo lo que se conoce (sin sexo o sin edad no se escribe "Sin especificar"). */
fun summaryLine(animal: Animal, today: LocalDate): String =
    listOfNotNull(
        animal.breed,
        animal.sex?.let { sexLabel(it) },
        formatAge(animal.birthDate, today).takeIf { it != NO_DATA }
    ).joinToString(" · ").uppercase()

@Composable
fun AnimalDetailScreen(
    viewModel: AnimalDetailViewModel,
    animalId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenClinicalHistory: (String) -> Unit,
    onRegisterEvent: (String) -> Unit,
    onScheduleVaccination: (String) -> Unit,
    onDeactivated: () -> Unit = onBack,
    onSold: () -> Unit = onBack,
    onEditFarm: (String) -> Unit = {}
) {
    val state = viewModel.state.value
    val animal = state.data

    // US30: cuando la venta se registra, la pantalla vuelve a la lista.
    LaunchedEffect(viewModel.sold.value) {
        if (viewModel.sold.value) onSold()
    }

    if (viewModel.sellingForm.value) {
        SaleDialog(
            defaultDate = viewModel.defaultSaleDate(),
            errors = viewModel.saleErrors.value,
            onConfirm = viewModel::confirmSale,
            onCancel = viewModel::cancelSale
        )
    }

    // US08: cuando la baja se confirma, la pantalla vuelve a la lista (donde el animal ya no aparece).
    LaunchedEffect(viewModel.deactivated.value) {
        if (viewModel.deactivated.value) onDeactivated()
    }

    if (viewModel.confirmingDeactivation.value) {
        DeactivateDialog(onConfirm = viewModel::confirmDeactivation, onCancel = viewModel::cancelDeactivation)
    }

    // US36: al volver la red, la ficha se actualiza sola.
    OnNetworkAvailable(enabled = viewModel.offline.value) { viewModel.load() }

    // La pantalla vive en el back stack: al volver de editar hay que recargar para ver los cambios.
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose { }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
    ) {
        when {
            state.isLoading && animal == null -> LoadingBox()
            animal == null -> {
                ErrorMessage(message = localizedMessage(state.message), onRetry = { viewModel.load() })
                RoundIconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                ) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.animal_back), modifier = Modifier.size(20.dp), tint = TextPrimary) }
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Hero(animal = animal, onBack = onBack, onEdit = { onEdit(animalId) })
                // El resumen se solapa SummaryOverlap sobre la foto: este espacio compensa lo que sobresale del hero.
                Spacer(Modifier.height(SummaryOverlap + 24.dp))

                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (viewModel.offline.value) {
                        AlertBanner(text = offlineBannerText(viewModel.lastUpdated.value))
                    }
                    Text(text = stringResource(R.string.animal_detail_profile), style = SectionLabelStyle)
                    Text(text = stringResource(R.string.animal_detail_general_data), style = SectionTitleStyle)
                    GeneralData(animal = animal, today = LocalDate.now(), farmName = viewModel.farm.value?.name)
                    QrCard(code = animal.qrCode)

                    Spacer(Modifier.height(4.dp))
                    GethicsButton(
                        text = stringResource(R.string.animal_detail_history),
                        onClick = { onOpenClinicalHistory(animalId) },
                        modifier = Modifier.fillMaxWidth(),
                        outlined = true
                    )
                    GethicsButton(
                        text = stringResource(R.string.animal_detail_register_event),
                        onClick = { onRegisterEvent(animalId) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    GethicsButton(
                        text = stringResource(R.string.animal_detail_schedule_vaccine),
                        onClick = { onScheduleVaccination(animalId) },
                        modifier = Modifier.fillMaxWidth(),
                        outlined = true
                    )
                    animal.farmId?.let { farmId ->
                        GethicsButton(
                            text = stringResource(R.string.animal_detail_edit_farm),
                            onClick = { onEditFarm(farmId) },
                            modifier = Modifier.fillMaxWidth(),
                            outlined = true
                        )
                    }
                    viewModel.saleError.value?.let { error ->
                        AlertBanner(text = stringResource(R.string.animal_sale_error_prefix, localizedMessage(error)))
                    }
                    viewModel.deactivationError.value?.let { error ->
                        AlertBanner(text = stringResource(R.string.animal_deactivate_error_prefix, localizedMessage(error)))
                    }
                    if (animal.status == null || animal.status == AnimalStatus.ACTIVE.name) {
                        GethicsButton(
                            text = stringResource(R.string.animal_sale_button),
                            onClick = viewModel::requestSale,
                            modifier = Modifier.fillMaxWidth(),
                            isLoading = viewModel.selling.value
                        )
                        GethicsButton(
                            text = stringResource(R.string.animal_deactivate_button),
                            onClick = viewModel::requestDeactivation,
                            modifier = Modifier.fillMaxWidth(),
                            outlined = true,
                            isLoading = viewModel.deactivating.value,
                            border = BorderStroke(1.dp, DangerColor)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** Foto (o el toro del logo), botones circulares de volver y editar, y la tarjeta resumen solapada abajo. */
@Composable
private fun Hero(animal: Animal, onBack: () -> Unit, onEdit: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HeroHeight)
                .background(HeroBackground),
            contentAlignment = Alignment.Center
        ) {
            if (animal.photoUrl == null) {
                GethicsLogoMark(size = 120.dp, shape = CircleShape)
            } else {
                GlideImage(
                    imageModel = { animal.photoUrl },
                    modifier = Modifier.fillMaxSize(),
                    imageOptions = ImageOptions(contentScale = ContentScale.Crop, contentDescription = stringResource(R.string.animal_detail_photo)),
                    failure = { GethicsLogoMark(size = 120.dp, shape = CircleShape) }
                )
            }
        }

        RoundIconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
        ) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.animal_back), modifier = Modifier.size(20.dp), tint = TextPrimary) }
        RoundIconButton(
            onClick = onEdit,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
        ) { Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.animal_detail_edit), modifier = Modifier.size(20.dp), tint = TextPrimary) }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .offset(y = SummaryOverlap),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(text = summaryText(animal, LocalDate.now()), style = SummaryLineStyle)
                Spacer(Modifier.height(8.dp))
                Text(text = stringResource(R.string.animal_detail_tag, animal.tag), style = TagStyle)
            }
        }
    }
}

@Composable
private fun RoundIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier = modifier, shape = CircleShape, color = Color.White.copy(alpha = 0.92f), shadowElevation = 2.dp) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp), content = content)
    }
}

/** Cuadricula de dos columnas: Raza, Edad, Genero, Nacimiento, Peso, Codigo QR, Estado y Granja. */
@Composable
private fun GeneralData(animal: Animal, today: LocalDate, farmName: String?) {
    val genderIcon = if (animal.sex == AnimalSex.MALE.name) Icons.Outlined.Male else Icons.Outlined.Female
    val tiles = listOf(
        Tile(Icons.Outlined.Pets, stringResource(R.string.animal_detail_breed), animal.breed),
        Tile(Icons.Outlined.CalendarMonth, stringResource(R.string.animal_detail_age), ageText(animal.birthDate, today)),
        Tile(genderIcon, stringResource(R.string.animal_detail_gender), sexText(animal.sex)),
        Tile(Icons.Outlined.Event, stringResource(R.string.animal_detail_birth), formatBirthDate(animal.birthDate)),
        Tile(Icons.Outlined.MonitorWeight, stringResource(R.string.animal_detail_weight), animal.weightKg?.let { "${formatWeight(it)} kg" } ?: stringResource(R.string.animal_detail_weight_unset)),
        Tile(Icons.Outlined.QrCode2, stringResource(R.string.animal_detail_qr), animal.qrCode ?: NO_DATA),
        Tile(Icons.Outlined.Info, stringResource(R.string.animal_detail_status), animalStatusText(animal.status) ?: NO_DATA),
        Tile(
            Icons.Outlined.Agriculture,
            stringResource(R.string.animal_detail_farm),
            if (animal.farmId == null) stringResource(R.string.animal_detail_no_farm) else farmName ?: NO_DATA
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { tile -> InfoTile(tile, Modifier.weight(1f).fillMaxHeight()) }
                // Con un numero impar de datos, la ultima fila deja el hueco para que la tarjeta no se estire.
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** US29: el QR unico del animal como imagen (se puede escanear en campo), con su codigo debajo. */
@Composable
private fun QrCard(code: String?) {
    val bitmap = remember(code) { qrBitmap(code, 600)?.asImageBitmap() } ?: return
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Divider)) {
        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.animal_detail_qr_image),
                modifier = Modifier.size(180.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(text = code.orEmpty(), style = TileValueStyle)
        }
    }
}

private data class Tile(val icon: ImageVector, val label: String, val value: String)

@Composable
private fun InfoTile(tile: Tile, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Divider)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Surface(shape = RoundedCornerShape(10.dp), color = IconBackground) {
                Icon(tile.icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp), tint = Accent)
            }
            Spacer(Modifier.height(12.dp))
            Text(text = tile.label, style = TileLabelStyle)
            Text(text = tile.value, style = TileValueStyle)
        }
    }
}

private val DangerColor = Color(0xFFB3261E)

/** Mensajes de validacion de la venta en el idioma de la app; cualquier otro texto se muestra tal cual. */
@Composable
private fun localizedSaleError(error: String?): String? = when (error) {
    null -> null
    INVALID_PRICE_ERROR -> stringResource(R.string.animal_sale_error_price)
    INVALID_SALE_DATE_ERROR -> stringResource(R.string.animal_sale_error_date)
    FUTURE_SALE_DATE_ERROR -> stringResource(R.string.animal_sale_error_future)
    else -> error
}

/** US30: precio y fecha de la venta. "Cancelar" cierra el formulario sin llamar al backend. */
@Composable
private fun SaleDialog(
    defaultDate: String,
    errors: SaleErrors,
    onConfirm: (price: String, date: String) -> Unit,
    onCancel: () -> Unit
) {
    var price by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(defaultDate) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.animal_sale_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.animal_sale_message))
                GethicsTextField(
                    value = price,
                    onValueChange = { price = it },
                    label = stringResource(R.string.animal_sale_price_label),
                    keyboardType = KeyboardType.Decimal,
                    errorMessage = localizedSaleError(errors.price),
                    modifier = Modifier.fillMaxWidth()
                )
                GethicsTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = stringResource(R.string.animal_sale_date_label),
                    helperText = stringResource(R.string.animal_sale_date_hint),
                    errorMessage = localizedSaleError(errors.date),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(price, date) }) { Text(stringResource(R.string.animal_sale_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.animal_cancel)) }
        }
    )
}

/** US08: confirmacion de la baja. "Cancelar" cierra el dialogo sin llamar al backend (escenario 2). */
@Composable
private fun DeactivateDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.animal_deactivate_title)) },
        text = { Text(stringResource(R.string.animal_deactivate_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.animal_deactivate_confirm), color = DangerColor)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.animal_deactivate_keep)) }
        }
    )
}
