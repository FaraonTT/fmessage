@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Полоса аккаунтов над настройками: нажатие переключает аккаунт, «Добавить» открывает вход */
@Composable
fun AccountBar(onAdd: () -> Unit) {
    val list = Api.accounts
    val limit = Api.accountLimit
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            list.forEach { a ->
                FilterChip(
                    selected = a.uid == Api.uid, onClick = { Api.switchTo(a.uid) },
                    label = { Text("@" + a.nick) },
                    leadingIcon = { Icon(Icons.Outlined.Person, null, Modifier.size(18.dp)) }
                )
            }
            if (list.size < limit) AssistChip(
                onClick = onAdd, label = { Text("Добавить") },
                leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) }
            )
        }
        Text(
            if (list.size >= limit) "Устройство заняло ${list.size}/$limit аккаунтов" else "Аккаунтов на устройстве: ${list.size}/$limit",
            Modifier.padding(start = 20.dp, top = 4.dp), style = MaterialTheme.typography.labelSmall,
            color = if (list.size >= limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
