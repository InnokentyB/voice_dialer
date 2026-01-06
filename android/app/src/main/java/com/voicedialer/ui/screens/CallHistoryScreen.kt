package com.voicedialer.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.voicedialer.data.AppDatabase
import com.voicedialer.data.CallRecord
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    database: AppDatabase,
    onBackClick: () -> Unit,
    onCallClick: (String) -> Unit,
    onSaveContactClick: (String) -> Unit
) {
    val callHistory by database.callHistoryDao().getAllCalls().collectAsState(initial = emptyList())
    val contacts by database.contactDao().getAllContacts().collectAsState(initial = emptyList())
    val contactsMap = remember(contacts) { contacts.associate { it.userId to it.displayName } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Call History") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (callHistory.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No call history yet", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(callHistory) { record ->
                    CallHistoryItem(record, onCallClick, onSaveContactClick, contactsMap)
                    Divider(modifier = Modifier.padding(vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
fun CallHistoryItem(
    record: CallRecord, 
    onCallClick: (String) -> Unit, 
    onSaveContactClick: (String) -> Unit,
    contactsMap: Map<String, String>
) {
    val sdf = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
    val dateString = sdf.format(Date(record.timestamp))
    
    // Resolve name: Local Contact > Saved Record Name > Remote ID
    val savedName = contactsMap[record.remoteUserId]
    val displayName = savedName ?: record.displayName ?: record.remoteUserId
    val isUnknown = savedName == null

    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val (icon, color) = when {
            record.direction == "INCOMING" && record.status == "MISSED" -> Icons.Default.CallMissed to Color.Red
            record.direction == "INCOMING" -> Icons.Default.CallReceived to (if (record.status == "ANSWERED") Color.Green else Color.Gray)
            else -> Icons.Default.CallMade to Color.Blue
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        
        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = "$dateString • ${formatDuration(record.duration)}",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }

        if (isUnknown) {
            IconButton(onClick = { onSaveContactClick(record.remoteUserId) }) {
                Icon(Icons.Default.Add, contentDescription = "Save Contact", tint = MaterialTheme.colorScheme.primary)
            }
        }

        IconButton(onClick = { onCallClick(record.remoteUserId) }) {
            Icon(Icons.Default.CallMade, contentDescription = "Call Back", tint = Color.Green)
        }
    }
}

fun formatDuration(seconds: Long): String {
    if (seconds == 0L) return "0s"
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}
