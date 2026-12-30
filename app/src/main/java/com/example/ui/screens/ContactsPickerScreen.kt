package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bridge.PhoneContactsHelper
import com.example.bridge.WaContact
import com.example.ui.components.EmptyStateView
import com.example.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsPickerScreen(
  contacts: List<WaContact>,
  resolveMediaUrl: (String?) -> String?,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSyncPhoneContacts: () -> Unit,
  onPickContact: (WaContact) -> Unit,
  onStartByManualPhone: (String) -> Unit,
) {
  val context = LocalContext.current
  var hasPermission by remember { mutableStateOf(PhoneContactsHelper.hasPermission(context)) }
  var query by remember { mutableStateOf("") }
  var showManualDialog by remember { mutableStateOf(false) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasPermission = granted
    if (granted) onSyncPhoneContacts()
  }

  LaunchedEffect(hasPermission) {
    if (hasPermission && contacts.isEmpty()) {
      onSyncPhoneContacts()
    }
  }

  val filtered = remember(contacts, query) {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) contacts else contacts.filter {
      it.name.lowercase().contains(needle) || it.phone.contains(needle)
    }
  }

  if (showManualDialog) {
    var phoneInput by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showManualDialog = false },
      title = { Text(stringResource(R.string.action_new_chat)) },
      text = {
        OutlinedTextField(
          value = phoneInput,
          onValueChange = { phoneInput = it },
          label = { Text(stringResource(R.string.bridge_phone_label)) },
          placeholder = { Text("6281234567890") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showManualDialog = false
            onStartByManualPhone(phoneInput)
          },
          enabled = phoneInput.count { it.isDigit() } >= 7,
        ) {
          Text(stringResource(R.string.action_new_chat))
        }
      },
      dismissButton = {
        TextButton(onClick = { showManualDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("contacts_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
          }
        },
        title = {
          Column {
            Text(stringResource(R.string.contacts_picker_title), style = MaterialTheme.typography.titleLarge)
            Text("${contacts.size} contacts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        },
        actions = {
          IconButton(onClick = { showManualDialog = true }, modifier = Modifier.testTag("manual_phone_chat_button")) {
            Icon(Icons.Rounded.Dialpad, contentDescription = "Enter number")
          }
          IconButton(
            onClick = {
              if (hasPermission) onSyncPhoneContacts()
              else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            enabled = !isBusy,
            modifier = Modifier.testTag("sync_phone_contacts_button"),
          ) {
            Icon(Icons.Rounded.Sync, contentDescription = "Sync contacts")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      if (!hasPermission) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Contacts, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
              text = stringResource(R.string.contacts_permission_banner),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(
              onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("Allow")
            }
          }
        }
      }

      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text(stringResource(R.string.search_people_placeholder)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
        trailingIcon = {
          if (query.isNotEmpty()) {
            IconButton(onClick = { query = "" }) {
              Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp)
          .testTag("search_contacts_input"),
      )

      if (filtered.isEmpty()) {
        EmptyStateView(
          icon = Icons.Rounded.Person,
          title = "No contacts synced yet",
          body = "Tap Sync above to load saved contacts from your phone and WhatsApp.",
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(filtered, key = { it.jid }) { contact ->
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = MaterialTheme.colorScheme.surface,
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable { onPickContact(contact) }
                .testTag("contact_row_${contact.phone}"),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                UserAvatar(
                  name = contact.name,
                  photoUrl = resolveMediaUrl(contact.avatarUrl),
                  size = 46.dp,
                  cornerRadius = 18.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = contact.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "+${contact.phone}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
