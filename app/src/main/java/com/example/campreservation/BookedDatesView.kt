/*
 * Shows campsite owners the current and upcoming nights booked for one listing.
 */
package com.example.campreservation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Displays booked night ranges and updates them as reservations change.
 *
 * @param campsite Campsite whose bookings are shown.
 * @param reservations Repository used to observe the reservations for this campsite.
 * @param onBack Returns to the campsite details.
 */
@Composable
internal fun BookedDatesView(
    campsite: Campsite,
    reservations: ReservationRepository,
    onBack: () -> Unit
) {
    var attempt by remember(campsite.campsiteId) { mutableIntStateOf(0) }
    var result by remember(campsite.campsiteId, attempt) {
        mutableStateOf<Result<List<Reservation>>?>(null)
    }

    BackHandler(onBack = onBack)
    DisposableEffect(campsite.campsiteId, reservations, attempt) {
        val listener = reservations.listenToCampsiteReservations(campsite.campsiteId) { result = it }
        onDispose { listener.remove() }
    }

    val dateKey = remember { SimpleDateFormat("yyyyMMdd", Locale.US) }
    val dateLabel = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val snapshot = result
    val ranges = snapshot?.getOrNull()?.let { AvailabilitySchedule(campsite, it).currentBookedDateRanges() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBack) { Text("Back") }
                Text("Booked dates", style = MaterialTheme.typography.headlineMedium)
                Text(campsite.campName, style = MaterialTheme.typography.titleMedium)
            }
        }

        when {
            snapshot == null -> item { CircularProgressIndicator() }
            snapshot.isFailure -> item {
                Text("Could not load booked dates.", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { attempt++ }) { Text("Retry") }
            }
            ranges.isNullOrEmpty() -> item { Text("No current or upcoming bookings.") }
            else -> items(ranges) { range ->
                val first = dateLabel.format(checkNotNull(dateKey.parse(range.start)))
                val last = dateLabel.format(checkNotNull(dateKey.parse(range.endInclusive)))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (first == last) first else "$first – $last",
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}
