@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.fmessage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Стикеры (SQL v13). Два вида, всё бесплатно:
 *  1) встроенные «эмодзи-стикеры»: обычное текстовое сообщение из 1–3 эмодзи, в чате рисуется крупно без пузыря;
 *  2) наборы из картинок: пользователь создаёт набор, загружает PNG до 512 точек, другие добавляют набор по адресу.
 *     Стикер-картинка в чате — сообщение с image_url, в котором есть «/sticker-», и пустым текстом.
 */
data class StickerPack(val id: Long, val title: String, val slug: String, val owner: String)

data class StickerItem(val id: Long, val url: String)

val emojiStickers = listOf(
    "😀", "😂", "🥰", "😍", "😎", "🤔",
    "😭", "😡", "👍", "👎", "👏", "🙏",
    "🔥", "❤️", "💔", "🎉", "🤝", "😴",
    "🤯", "🥳", "😅", "🙈", "👀", "💯"
)

/** Сообщение состоит только из 1–3 эмодзи (букв, цифр и пробелов нет) */
fun isEmojiOnly(s: String): Boolean {
    if (s.isEmpty() || s.length > 14) return false
    var symbols = 0
    var i = 0
    while (i < s.length) {
        val cp = s.codePointAt(i)
        i += Character.charCount(cp)
        val t = Character.getType(cp)
        if (t == Character.OTHER_SYMBOL.toInt()) symbols++
        else if (t != Character.NON_SPACING_MARK.toInt() && t != Character.FORMAT.toInt() &&
            t != Character.MODIFIER_SYMBOL.toInt() && t != Character.ENCLOSING_MARK.toInt()
        ) return false
    }
    return symbols in 1..3
}

fun isStickerImage(m: Msg): Boolean = m.image != null && m.body.isEmpty() && m.image.contains("/sticker-")

private fun packOf(o: JSONObject) = StickerPack(o.getLong("id"), o.getString("title"), o.getString("slug"), o.getString("owner_id"))

private suspend fun loadInstalled(): List<StickerPack> = runCatching {
    val a = Api.rows("user_sticker_packs?user_id=eq.${Api.uid}&select=added_at,sticker_packs(id,title,slug,owner_id)&order=added_at")
    (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("sticker_packs")?.let { o -> packOf(o) } }
}.getOrDefault(emptyList())

private suspend fun loadPackStickers(packId: Long): List<StickerItem> = runCatching {
    val a = Api.rows("stickers?pack_id=eq.$packId&select=id,image_url&order=id")
    List(a.length()) { StickerItem(a.getJSONObject(it).getLong("id"), a.getJSONObject(it).getString("image_url")) }
}.getOrDefault(emptyList())

/** Картинка из галереи → PNG до 512 точек по большой стороне (прозрачность сохраняется) */
private fun readSticker(ctx: Context, uri: Uri): ByteArray? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1500) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    if (bmp == null) null else {
        val scale = minOf(1f, 512f / maxOf(bmp.width, bmp.height))
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.PNG, 100, bos)
        bos.toByteArray()
    }
} catch (e: Exception) { null }

/** Панель стикеров внизу чата: эмодзи, мои наборы, управление наборами */
@Composable
fun StickerSheet(onDismiss: () -> Unit, onEmoji: (String) -> Unit, onSticker: (String) -> Unit) {
    var packs by remember { mutableStateOf<List<StickerPack>>(emptyList()) }
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) { packs = loadInstalled() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Эмодзи") })
                packs.forEachIndexed { i, p ->
                    FilterChip(selected = tab == i + 1, onClick = { tab = i + 1 }, label = { Text(p.title, maxLines = 1) })
                }
                FilterChip(selected = tab == -1, onClick = { tab = -1 }, label = { Text("Наборы") })
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 380.dp)) {
                when {
                    tab == -1 -> ManagePacks(packs, onChanged = { tick++ })
                    tab >= 1 && tab - 1 < packs.size -> PackGrid(packs[tab - 1], onSticker)
                    else -> EmojiGrid(onEmoji)
                }
            }
        }
    }
}

@Composable
private fun EmojiGrid(onEmoji: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        emojiStickers.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { e ->
                    Text(e, fontSize = 36.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onEmoji(e) }.padding(6.dp))
                }
            }
        }
    }
}

@Composable
private fun PackGrid(pack: StickerPack, onSticker: (String) -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var items by remember(pack.id) { mutableStateOf<List<StickerItem>?>(null) }
    var del by remember { mutableStateOf<StickerItem?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(pack.id, tick) { items = loadPackStickers(pack.id) }
    val mine = pack.owner == Api.uid
    val l = items
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (l == null) CircularProgressIndicator()
        else if (l.isEmpty()) Text(
            if (mine) "В наборе пока пусто. Добавьте стикер в разделе «Наборы»." else "В наборе пока пусто",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ) else {
            l.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        AsyncImage(
                            s.url, null,
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .combinedClickable(onClick = { onSticker(s.url) }, onLongClick = { if (mine) del = s }),
                            contentScale = ContentScale.Fit
                        )
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (mine) Text("Долгое нажатие на стикере — удалить", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val d = del
    if (d != null) Confirm("Удалить стикер?", "Он исчезнет из набора навсегда.", "Удалить", { del = null }) {
        sc.launch {
            Api.problem(Api.rest("DELETE", "stickers?id=eq.${d.id}", null, "return=minimal"))?.let { toast(ctx, it) }
            tick++
        }
    }
}

@Composable
private fun ManagePacks(installed: List<StickerPack>, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var dlg by remember { mutableStateOf("") }
    var addTo by remember { mutableStateOf(0L) }
    var delPack by remember { mutableStateOf<StickerPack?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val target = addTo
        if (uri != null && target != 0L) sc.launch {
            busy = true
            val b = withContext(Dispatchers.IO) { readSticker(ctx, uri) }
            val url = if (b == null) null else Api.upload("sticker-${System.currentTimeMillis()}.png", b, "image/png")
            if (url == null) toast(ctx, "Не удалось загрузить картинку")
            else {
                val e = Api.problem(Api.rest("POST", "rpc/sticker_add", JSONObject().put("p_pack", target).put("p_image", url).put("p_emoji", JSONObject.NULL)))
                if (e != null) toast(ctx, e) else toast(ctx, "Стикер добавлен")
            }
            busy = false
            onChanged()
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { dlg = "create" }) { Text("Создать набор") }
            OutlinedButton(onClick = { dlg = "install" }) { Text("Добавить по адресу") }
        }
        if (busy) CircularProgressIndicator()
        if (installed.isEmpty()) Text("Наборов пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant)
        installed.forEach { p ->
            val mine = p.owner == Api.uid
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.title, fontWeight = FontWeight.SemiBold)
                    Text(
                        "@" + p.slug + if (mine) " · ваш набор" else "",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (mine) TextButton(onClick = { addTo = p.id; pick.launch("image/*") }) { Text("Добавить стикер") }
                        TextButton(onClick = { delPack = p }) {
                            Text(if (mine) "Удалить набор" else "Убрать", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    if (dlg == "create") FormDialog(
        title = "Новый набор", labels = listOf("Название", "Адрес (a-z, 0-9, _)"),
        onDismiss = { dlg = "" }, onDone = { dlg = ""; onChanged() }
    ) { v ->
        Api.rest("POST", "rpc/sticker_pack_create", JSONObject().put("p_title", v[0].trim()).put("p_slug", v[1].trim().lowercase()))
    }
    if (dlg == "install") FormDialog(
        title = "Добавить набор", labels = listOf("Адрес набора"),
        onDismiss = { dlg = "" }, onDone = { dlg = ""; onChanged() }
    ) { v ->
        Api.rest("POST", "rpc/sticker_pack_install", JSONObject().put("p_slug", v[0].trim().removePrefix("@").lowercase()))
    }
    val dp = delPack
    if (dp != null) {
        val mine = dp.owner == Api.uid
        Confirm(
            if (mine) "Удалить набор «${dp.title}»?" else "Убрать набор «${dp.title}»?",
            if (mine) "Набор и все его стикеры исчезнут у всех. Уже отправленные в чаты стикеры останутся." else "Вы сможете добавить его снова по адресу @${dp.slug}.",
            if (mine) "Удалить" else "Убрать", { delPack = null }
        ) {
            sc.launch {
                val r = if (mine) Api.rest("DELETE", "sticker_packs?id=eq.${dp.id}", null, "return=minimal")
                else Api.rest("DELETE", "user_sticker_packs?user_id=eq.${Api.uid}&pack_id=eq.${dp.id}", null, "return=minimal")
                Api.problem(r)?.let { toast(ctx, it) }
                onChanged()
            }
        }
    }
}
