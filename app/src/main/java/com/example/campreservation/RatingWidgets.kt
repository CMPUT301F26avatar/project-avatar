package com.example.campreservation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Average, star picker and comment box for one campsite. The caller owns all the data. */
@Composable
fun RatingSection(
    average: Double?,
    count: Int,
    myStars: Int?,
    message: String?,
    onSubmit: (stars: Int, comment: String) -> Unit
) {
    var stars by remember(myStars) { mutableStateOf(myStars ?: 0) }
    var comment by remember { mutableStateOf("") }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (average != null) "%.1f / 5 (%d ratings)".format(average, count) else "No ratings yet",
            style = MaterialTheme.typography.titleMedium
        )
        Row {
            for (i in 1..RatingSystem.MAX_STARS) {
                TextButton(onClick = { stars = i }) { Text(if (i <= stars) "★" else "☆") }
            }
        }
        OutlinedTextField(
            value = comment, onValueChange = { comment = it },
            label = { Text("Comment (optional)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { onSubmit(stars, comment) }, enabled = stars > 0) {
            Text(if (myStars != null) "Update rating" else "Submit rating")
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }
}