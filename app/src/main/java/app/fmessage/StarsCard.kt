package app.fmessage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** id служебного «подарка», которым в чате показывается перевод fStars (SQL v17) */
const val STARS_CARD = "stars"

/** Перевод fStars в переписке: такая же карточка, как у подарка, но в профиль она не попадает */
@Composable
fun StarsNotice(m: Msg, peerName: String) {
    val mine = m.from == Api.uid
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
        Card(
            shape = RoundedCornerShape(32.dp), modifier = Modifier.width(264.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (mine) "Вы отправили fStars" else "Вам перевод", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (mine) "для $peerName" else "от $peerName", style = MaterialTheme.typography.bodySmall, color = muted)
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.size(140.dp).clip(RoundedCornerShape(40.dp))
                        .background(Brush.radialGradient(listOf(Color(0xFF4A2CB0), Color(0xFF0B0221)))),
                    Alignment.Center
                ) { VoidStar(Modifier.size(104.dp)) }
                Spacer(Modifier.height(10.dp))
                Text(
                    "${m.giftPrice} ★ fStars",
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (m.body.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(m.body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeOf(m.at), style = MaterialTheme.typography.labelSmall, color = muted)
                    if (mine) {
                        Spacer(Modifier.width(4.dp))
                        StatusMark(m, muted)
                    }
                }
            }
        }
    }
}
