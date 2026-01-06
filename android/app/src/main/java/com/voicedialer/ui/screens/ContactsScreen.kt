package com.voicedialer.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.voicedialer.data.AppDatabase
import com.voicedialer.data.Contact
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    database: AppDatabase,
    initialUserId: String? = null,
    onBackClick: () -> Unit,
    onContactClick: (String) -> Unit // returns userId
) {
    val contacts by database.contactDao().getAllContacts().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    // Show dialog automatically if initialUserId is present, but only once
    var showAddDialog by remember { mutableStateOf(initialUserId != null) }
    // Initialize ID field if provided
    var initialIdState by remember { mutableStateOf(initialUserId ?: "") }

    // Clear initial ID from state ensuring we don't reopen if composition recreates but logic shouldn't
    // Actually, handling "one-off" events in Compose with navigation args can be tricky. 
    // Using a LaunchedEffect or just initializing state is usually enough if the screen is fresh.

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Contacts") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Contact")
            }
        }
    ) { padding ->
        if (contacts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No contacts yet", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(contacts) { contact ->
                    ContactItem(
                        contact = contact,
                        onCallClick = { onContactClick(contact.userId) },
                        onDeleteClick = {
                            scope.launch {
                                database.contactDao().deleteContact(contact.userId)
                            }
                        }
                    )
                    Divider(modifier = Modifier.padding(vertical = 4.dp))
                }
            }
        }

        if (showAddDialog) {
            AddContactDialog(
                initialId = initialIdState,
                onDismiss = { showAddDialog = false },
                onSave = { name, id ->
                    scope.launch {
                        database.contactDao().insertContact(Contact(userId = id, displayName = name))
                    }
                    showAddDialog = false
                    // If we were opened with an initial ID (likely for saving), 
                    // maybe we want to go back automatically? 
                    // For now, let's keep the user here.
                }
            )
        }
    }
}

@Composable
fun ContactItem(
    contact: Contact,
    onCallClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = contact.displayName, style = MaterialTheme.typography.titleMedium)
            Text(text = contact.userId, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        
        IconButton(onClick = onCallClick) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Call", modifier = Modifier.rotate(135f)) // Simulate call arrow
        }
        
        IconButton(onClick = onDeleteClick) {
            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
        }
    }
}

// Helper to rotate the ArrowBack to look like a call made arrow if needed, 
// or just use standard icons. Let's use standard icons for simplicity in imports.
// Re-implementing icon selection to be simple.

@Composable
fun AddContactDialog(initialId: String = "", onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf(initialId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = id,
                    onValueChange = { id = it },
                    label = { Text("User ID") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank() && id.isNotBlank()) onSave(name, id) },
                enabled = name.isNotBlank() && id.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

// Extension to rotate modifier since it's common
// Extension to rotate modifier since it's common
fun Modifier.rotate(degrees: Float) = this.then(Modifier.graphicsLayer(rotationZ = degrees))
