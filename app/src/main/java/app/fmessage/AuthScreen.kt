@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Вход и регистрация только по нику и паролю. С onBack экран служит для добавления ещё одного аккаунта */
@Composable
fun AuthScreen(onBack: (() -> Unit)? = null, onDone: () -> Unit) {
    var nick by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var reg by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val sc = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    val vt = if (show) VisualTransformation.None else PasswordVisualTransformation()

    fun handle(r: AuthRes) {
        when (r) {
            is AuthRes.Ok -> onDone()
            is AuthRes.Code -> err = "Сервер просит подтвердить почту. В Supabase выключите Confirm email (Auth → Providers → Email)"
            is AuthRes.Fail -> err = r.msg
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.primaryContainer, c.background)))) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (onBack != null) Row(Modifier.fillMaxWidth()) { TextButton(onClick = onBack) { Text("Отмена") } }
            Spacer(Modifier.height(if (onBack != null) 8.dp else 32.dp))
            Appear {
                Box(
                    Modifier.size(96.dp).background(Brush.linearGradient(listOf(c.primary, c.tertiary)), RoundedCornerShape(30.dp)),
                    Alignment.Center
                ) { Icon(Icons.Filled.Chat, null, Modifier.size(48.dp), tint = c.onPrimary) }
            }
            Spacer(Modifier.height(16.dp))
            Text("fMessage", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
            Text(
                if (onBack != null) "Добавить аккаунт" else "Общайтесь быстро и красиво",
                color = c.onPrimaryContainer.copy(alpha = 0.75f)
            )
            Spacer(Modifier.height(28.dp))
            Appear {
                Card(
                    shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = c.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                            listOf("Вход", "Регистрация").forEachIndexed { i, l ->
                                ToggleButton(
                                    checked = reg == (i == 1), onCheckedChange = { reg = (i == 1); err = "" },
                                    shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                    modifier = Modifier.weight(1f)
                                ) { Text(l) }
                            }
                        }
                        OutlinedTextField(
                            nick, { v -> nick = v.lowercase().filter { (it.isLetterOrDigit() && it.code < 128) || it == '_' }.take(20) },
                            Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                            label = { Text(if (reg) "Ник (уникальный)" else "Ник") }, leadingIcon = { Icon(Icons.Outlined.Person, null) },
                            supportingText = if (reg) ({ Text("a–z, 0–9, _ · от 3 символов · по нему вас найдут") }) else null
                        )
                        OutlinedTextField(
                            pw, { pw = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                            label = { Text("Пароль") }, leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                            visualTransformation = vt,
                            trailingIcon = {
                                IconButton(onClick = { show = !show }) {
                                    Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Показать пароль")
                                }
                            }
                        )
                        AnimatedVisibility(reg) {
                            OutlinedTextField(
                                pw2, { pw2 = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                                label = { Text("Повторите пароль") }, leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                                visualTransformation = vt, isError = pw2.isNotEmpty() && pw2 != pw
                            )
                        }
                        if (err.isNotEmpty()) Text(err, color = c.error)
                        Button(
                            onClick = {
                                if (nick.length < 3) { err = "Ник от 3 символов"; return@Button }
                                if (pw.length < 6) { err = "Пароль от 6 символов"; return@Button }
                                if (reg && pw != pw2) { err = "Пароли не совпадают"; return@Button }
                                busy = true; err = ""
                                sc.launch {
                                    val r = if (reg) Api.signUp(nick, pw) else Api.login(nick, pw)
                                    busy = false
                                    handle(r)
                                }
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().height(56.dp)
                        ) {
                            if (busy) LoadingIndicator(Modifier.size(34.dp))
                            else Text(if (reg) "Создать аккаунт" else "Войти", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Пароль нельзя восстановить — запомните его",
                style = MaterialTheme.typography.bodySmall,
                color = c.onPrimaryContainer.copy(alpha = 0.7f), textAlign = TextAlign.Center
            )
        }
    }
}
