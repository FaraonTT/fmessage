package app.fmessage

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Варианты значка приложения. alias — имя activity-alias в манифесте; картинки копирует из logo/ сборка в Actions */
enum class AppIcon(val alias: String, val title: String, val sub: String, val image: Int, val premium: Boolean = false) {
    New("IconNew", "Новый дизайн", "Стандартная", R.drawable.icon_new),
    NewPixel("IconNewPixel", "Новый дизайн", "Pixel", R.drawable.icon_new_pixel),
    Default("IconDefault", "Старый дизайн", "Стандартная", R.drawable.icon_default),
    DefPixel("IconDefPixel", "Старый дизайн", "Pixel", R.drawable.icon_def_pixel),
    Exclusive("IconExclusive", "Exclusive Edition", "Только с fPremium", R.drawable.icon_new_corrupted, true)
}

private fun component(c: Context, i: AppIcon) = ComponentName(c.packageName, "app.fmessage.${i.alias}")

/** Пока значок не меняли, все alias в состоянии DEFAULT — действует New из манифеста */
fun currentIcon(c: Context): AppIcon = AppIcon.values().firstOrNull {
    c.packageManager.getComponentEnabledSetting(component(c, it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
} ?: AppIcon.New

fun setAppIcon(c: Context, icon: AppIcon) {
    fun set(i: AppIcon, on: Boolean) = c.packageManager.setComponentEnabledSetting(
        component(c, i),
        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP
    )
    // сначала включаем новый, чтобы приложение ни на миг не осталось без значка
    set(icon, true)
    AppIcon.values().filter { it != icon }.forEach { set(it, false) }
}

/** Если fPremium закончился, а стоит эксклюзивный значок, возвращаем стандартный */
suspend fun enforceIconAccess(c: Context) {
    if (!currentIcon(c).premium) return
    val p = Api.profile() ?: return
    if (!p.premium) setAppIcon(c, AppIcon.New)
}

@Composable
fun IconDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var selected by remember { mutableStateOf(currentIcon(ctx)) }
    var premium by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { premium = Api.profile()?.premium == true }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Иконка приложения") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AppIcon.values().forEach { i ->
                    val locked = i.premium && !premium
                    ListItem(
                        headlineContent = { Text(i.title) },
                        supportingContent = { Text(i.sub) },
                        leadingContent = { Image(painterResource(i.image), null, Modifier.size(56.dp).clip(RoundedCornerShape(18.dp))) },
                        trailingContent = {
                            if (locked) Icon(Icons.Filled.Lock, "Нужен fPremium")
                            else RadioButton(selected = selected == i, onClick = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            if (locked) toast(ctx, "Эта иконка доступна с fPremium")
                            else if (selected != i) {
                                setAppIcon(ctx, i)
                                selected = i
                                toast(ctx, "Значок обновится через несколько секунд")
                            }
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}
