package com.jamsell.gethics.finance.presentation.finance_summary

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.jamsell.gethics.R
import com.jamsell.gethics.finance.data.FinancialSummaryResponse
import com.jamsell.gethics.finance.data.FinancialTransactionStatus
import com.jamsell.gethics.finance.data.FinancialTransactionType
import com.jamsell.gethics.finance.data.TransactionResponse
import com.jamsell.gethics.shared.ui.components.ErrorMessage
import com.jamsell.gethics.shared.ui.components.GethicsCard
import com.jamsell.gethics.shared.ui.components.LoadingBox
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val IncomeColor = Color(0xFF2E7D32)
private val ExpenseColor = Color(0xFFC62828)

@Composable
fun FinanceSummaryScreen(
    viewModel: FinanceSummaryViewModel,
    onRegisterTransaction: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state = viewModel.state.value
    val period = viewModel.period.value
    val type = viewModel.type.value
    val status = viewModel.status.value
    val range = viewModel.range.value
    val summary = state.data
    var showRangeDialog by remember { mutableStateOf(false) }

    // La pantalla vive en el back stack: al volver del registro hay que refrescar para ver el movimiento nuevo.
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose { }
    }

    if (showRangeDialog) {
        RangeDialog(
            onDismiss = { showRangeDialog = false },
            onConfirm = { from, to ->
                if (viewModel.applyRange(from, to)) showRangeDialog = false
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.finance_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_open))
                }
            }

            PeriodSelector(
                period = period,
                range = range,
                onPrevious = viewModel::previousMonth,
                onNext = viewModel::nextMonth,
                onToggleAll = viewModel::toggleAll,
                onClearRange = viewModel::clearRange
            )

            FilterBar(
                type = type,
                status = status,
                hasRange = range != null,
                onType = viewModel::selectType,
                onStatus = viewModel::selectStatus,
                onOpenRange = { showRangeDialog = true },
                onClear = viewModel::clearFilters
            )

            when {
                state.isLoading -> LoadingBox()
                summary != null -> SummaryContent(summary, voidedView = status == FinancialTransactionStatus.VOIDED)
                state.message.isNotEmpty() -> ErrorMessage(message = state.message, onRetry = viewModel::load)
                else -> LoadingBox()
            }
        }

        FloatingActionButton(
            onClick = onRegisterTransaction,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.finance_register))
        }
    }
}

@Composable
private fun PeriodSelector(
    period: YearMonth?,
    range: DateRange?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleAll: () -> Unit,
    onClearRange: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (range != null) {
            val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            Text(
                text = "${range.from.format(format)} – ${range.to.format(format)}",
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium
            )
        } else if (period != null) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
            }
            Text(
                text = period.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = onNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        } else {
            Text(
                text = stringResource(R.string.finance_all_history),
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (range != null) {
                TextButton(onClick = onClearRange) {
                    Text(stringResource(R.string.finance_filter_clear_range))
                }
            } else {
                TextButton(onClick = onToggleAll) {
                    Text(stringResource(if (period != null) R.string.finance_see_all else R.string.finance_by_month))
                }
            }
        }
    }
}

/** US-41: filtros por tipo, estado y rango de fechas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBar(
    type: FinancialTransactionType?,
    status: FinancialTransactionStatus,
    hasRange: Boolean,
    onType: (FinancialTransactionType?) -> Unit,
    onStatus: (FinancialTransactionStatus) -> Unit,
    onOpenRange: () -> Unit,
    onClear: () -> Unit
) {
    val hasFilters = type != null || status != FinancialTransactionStatus.ACTIVE || hasRange
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = type == null,
                onClick = { onType(null) },
                label = { Text(stringResource(R.string.finance_filter_type_all)) }
            )
            FilterChip(
                selected = type == FinancialTransactionType.INCOME,
                onClick = { onType(FinancialTransactionType.INCOME) },
                label = { Text(stringResource(R.string.finance_income)) }
            )
            FilterChip(
                selected = type == FinancialTransactionType.EXPENSE,
                onClick = { onType(FinancialTransactionType.EXPENSE) },
                label = { Text(stringResource(R.string.finance_expense)) }
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = status == FinancialTransactionStatus.ACTIVE,
                onClick = { onStatus(FinancialTransactionStatus.ACTIVE) },
                label = { Text(stringResource(R.string.finance_filter_status_active)) }
            )
            FilterChip(
                selected = status == FinancialTransactionStatus.VOIDED,
                onClick = { onStatus(FinancialTransactionStatus.VOIDED) },
                label = { Text(stringResource(R.string.finance_filter_status_voided)) }
            )
            FilterChip(
                selected = hasRange,
                onClick = onOpenRange,
                label = { Text(stringResource(R.string.finance_filter_range)) }
            )
            if (hasFilters) {
                TextButton(onClick = onClear) {
                    Text(stringResource(R.string.finance_filter_clear))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangeDialog(onDismiss: () -> Unit, onConfirm: (LocalDate, LocalDate) -> Unit) {
    val pickerState = rememberDateRangePickerState()
    val startMillis = pickerState.selectedStartDateMillis
    val endMillis = pickerState.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = startMillis != null && endMillis != null,
                onClick = {
                    if (startMillis != null && endMillis != null) {
                        onConfirm(startMillis.toLocalDateUtc(), endMillis.toLocalDateUtc())
                    }
                }
            ) {
                Text(stringResource(R.string.finance_filter_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.finance_filter_cancel))
            }
        }
    ) {
        DateRangePicker(state = pickerState, modifier = Modifier.height(480.dp))
    }
}

/** El selector de fechas entrega la medianoche UTC del dia elegido. */
private fun Long.toLocalDateUtc(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun SummaryContent(summary: FinancialSummaryResponse, voidedView: Boolean) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GethicsCard {
                Text(stringResource(R.string.finance_balance), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = formatMoney(summary.balance),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (summary.balance < 0) ExpenseColor else IncomeColor
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    TotalCard(stringResource(R.string.finance_income), summary.totalIncome, IncomeColor)
                }
                Box(modifier = Modifier.weight(1f)) {
                    TotalCard(stringResource(R.string.finance_expense), summary.totalExpense, ExpenseColor)
                }
            }
        }
        if (summary.transactions.isEmpty()) {
            item {
                Text(
                    text = summary.message ?: stringResource(R.string.finance_empty),
                    modifier = Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(summary.transactions, key = { it.id }) { TransactionRow(it, voidedView) }
        }
    }
}

@Composable
private fun TotalCard(label: String, amount: Double, color: Color) {
    GethicsCard {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(
            text = formatMoney(amount),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun TransactionRow(transaction: TransactionResponse, voided: Boolean) {
    val isIncome = transaction.type == FinancialTransactionType.INCOME
    val decoration = if (voided) TextDecoration.LineThrough else TextDecoration.None
    GethicsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(transaction.category, fontWeight = FontWeight.SemiBold, textDecoration = decoration)
                val detail = listOfNotNull(transaction.date, transaction.description?.takeIf { it.isNotBlank() })
                Text(detail.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                if (voided) {
                    Text(
                        text = stringResource(R.string.finance_voided_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = ExpenseColor
                    )
                }
            }
            Text(
                text = (if (isIncome) "+ " else "- ") + formatMoney(transaction.amount),
                fontWeight = FontWeight.Bold,
                color = if (isIncome) IncomeColor else ExpenseColor,
                textDecoration = decoration
            )
        }
    }
}