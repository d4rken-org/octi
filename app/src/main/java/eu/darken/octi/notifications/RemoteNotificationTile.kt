package eu.darken.octi.notifications

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.darken.octi.R
import java.text.DateFormat
import java.util.Date

@Composable
internal fun RemoteNotificationTile(snapshot: RemoteNotificationSnapshot, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val title = stringResource(R.string.remote_notifications_label)
    Card(modifier = modifier, onClick = { expanded = true }) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.remote_notifications_count, snapshot.notifications.size))
        }
    }
    if (expanded) {
        val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(title) },
            text = {
                LazyColumn {
                    item { Text(stringResource(R.string.remote_notifications_count, snapshot.notifications.size)) }
                    items(snapshot.notifications) { entry ->
                        Text(entry.packageName, modifier = Modifier.padding(top = 12.dp))
                        Text(format.format(Date(entry.postedAtMillis)), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}
