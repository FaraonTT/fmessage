package app.fmessage

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class AppFont(val id: String, val name: String, val kind: String, val cyrillic: Boolean = true)

/**
 * Шрифты лежат в assets/fonts/<id>.ttf: их скачивает шаг сборки в GitHub Actions из репозитория google/fonts
 * (все под SIL Open Font License 1.1, тексты лицензий рядом: <id>-OFL.txt). Если файла нет, берётся системный шрифт.
 */
object Fonts {
    const val DEFAULT = "gsflex"
    val list = listOf(
        AppFont("gsflex", "Google Sans Flex", "Основной шрифт fMessage", cyrillic = false),
        AppFont("inter", "Inter", "Нейтральный, для интерфейсов"),
        AppFont("roboto", "Roboto", "Привычный по Android"),
        AppFont("opensans", "Open Sans", "Гуманистический, читаемый"),
        AppFont("montserrat", "Montserrat", "Городской геометрический"),
        AppFont("nunito", "Nunito", "Округлый и мягкий"),
        AppFont("manrope", "Manrope", "Современный"),
        AppFont("rubik", "Rubik", "Слегка скруглённый"),
        AppFont("raleway", "Raleway", "Изящный"),
        AppFont("onest", "Onest", "Современный, создан для кириллицы"),
        AppFont("golos", "Golos Text", "Создан для русскоязычных интерфейсов"),
        AppFont("notosans", "Noto Sans", "Универсальный"),
        AppFont("sourcesans3", "Source Sans 3", "Строгий"),
        AppFont("exo2", "Exo 2", "Технологичный"),
        AppFont("unbounded", "Unbounded", "Широкий, акцентный"),
        AppFont("comfortaa", "Comfortaa", "Круглый и дружелюбный"),
        AppFont("lora", "Lora", "С засечками"),
        AppFont("merriweather", "Merriweather", "С засечками, для чтения"),
        AppFont("playfair", "Playfair Display", "Контрастный, с засечками"),
        AppFont("jetbrains", "JetBrains Mono", "Моноширинный"),
        AppFont("caveat", "Caveat", "Рукописный")
    )

    private val cache = HashMap<String, FontFamily>()
    private var files: Set<String>? = null

    fun byId(id: String): AppFont = list.firstOrNull { it.id == id } ?: list.first()

    private fun files(c: Context): Set<String> =
        files ?: (runCatching { c.assets.list("fonts")?.toSet() }.getOrNull() ?: emptySet()).also { files = it }

    fun has(c: Context, id: String): Boolean = "$id.ttf" in files(c)

    fun family(c: Context, id: String): FontFamily {
        cache[id]?.let { return it }
        val f = if (!has(c, id)) FontFamily.Default else runCatching {
            FontFamily(listOf(400, 500, 600, 700).map { w ->
                Font(
                    "fonts/$id.ttf", c.applicationContext.assets, FontWeight(w), FontStyle.Normal,
                    FontVariation.Settings(FontWeight(w), FontStyle.Normal, FontVariation.weight(w))
                )
            })
        }.getOrDefault(FontFamily.Default)
        cache[id] = f
        return f
    }
}

fun Typography.withFamily(f: FontFamily): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f)
)

@Composable
fun FontsPage() {
    val ctx = LocalContext.current
    var license by remember { mutableStateOf(false) }
    val cur = Fonts.byId(Prefs.font)
    val curFam = remember(cur.id) { Fonts.family(ctx, cur.id) }
    val onP = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(cur.name, style = MaterialTheme.typography.labelLarge, color = onP)
            Text("Привет, fMessage!", style = MaterialTheme.typography.headlineMedium, fontFamily = curFam, fontWeight = FontWeight.Bold, color = onP)
            Text(
                "Съешь ещё этих мягких французских булок, да выпей чаю. The quick brown fox jumps over the lazy dog. 0123456789 ?!@#",
                style = MaterialTheme.typography.bodyLarge, fontFamily = curFam, color = onP
            )
            if (!cur.cyrillic) Text(
                "В этом шрифте нет кириллицы: русские буквы рисует системный шрифт телефона, латиница и цифры — Google Sans Flex.",
                style = MaterialTheme.typography.bodySmall, color = onP
            )
        }
    }
    Section("Выберите шрифт") {
        Fonts.list.forEach { f ->
            val ok = Fonts.has(ctx, f.id)
            val fam = remember(f.id) { Fonts.family(ctx, f.id) }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                ListItem(
                    headlineContent = { Text(f.name, fontFamily = fam, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Column {
                            Text("Привет, мир! Hello 123", fontFamily = fam)
                            Text(
                                when {
                                    !ok -> "Не вошёл в эту сборку"
                                    !f.cyrillic -> f.kind + " · без кириллицы"
                                    else -> f.kind + " · кириллица"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    leadingContent = { RadioButton(selected = Prefs.font == f.id, onClick = null, enabled = ok) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(enabled = ok) { Prefs.update { font = f.id } }
                )
            }
        }
    }
    Section("Лицензии") {
        SettingBlock {
            Text("Все шрифты — из Google Fonts под лицензией SIL Open Font License 1.1: их можно свободно использовать, в том числе в приложениях. Файлы лицензий лежат в приложении.")
            OutlinedButton(onClick = { license = true }) { Text("Лицензия: " + cur.name) }
        }
    }
    if (license) {
        val txt = remember(cur.id) {
            runCatching { ctx.assets.open("fonts/${cur.id}-OFL.txt").bufferedReader().use { it.readText() } }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { license = false }, title = { Text(cur.name) },
            text = {
                Text(
                    txt ?: "Текст лицензии не найден в сборке. Он доступен на https://openfontlicense.org",
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { TextButton(onClick = { license = false }) { Text("Закрыть") } }
        )
    }
}
