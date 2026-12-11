package fr.luba.poc.vision

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The open camera question ([CameraCheck]) with its frame: "Ignore" or "Keep stopped". Nothing when none is open. */
@Composable
fun CameraCheckDialog(onAnswer: (CameraCheck.Answer, Long) -> Unit) {
    val q by CameraCheck.pending.collectAsState()
    val question = q ?: return
    val bitmap by produceState<ImageBitmap?>(null, question.photo) {
        value = question.photo?.let { path -> withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() } }
    }
    LubaDialog(onDismissRequest = {}, dismissEnabled = false, title = tr("Camera stop: ignore it?", "Arrêt caméra : l'ignorer ?"), content = {
        Text(tr("${question.label} seen (${question.score} %): the robot is paused.", "${question.label} vu (${question.score} %) : le robot est en pause."),
            style = MaterialTheme.typography.bodyMedium)
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
            ?: Text(tr("Frame on its way from the gateway…", "Image en route depuis la passerelle…"), color = MammotionColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall)
        Text(tr("Ignore: the robot carries on and stops for that kind of object near here no more during this task. Keep stopped: the task ends, progress kept. No answer in ${CameraCheck.WAIT_MS / 60_000} min: it carries on as usual.",
            "Ignorer : le robot continue et ne s'arrête plus pour ce genre d'objet ici pendant cette tâche. Rester arrêté : la tâche s'arrête, avancement gardé. Sans réponse sous ${CameraCheck.WAIT_MS / 60_000} min : il continue comme d'habitude."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
    }, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            SecondaryPillButton(tr("Keep stopped", "Rester arrêté"), { onAnswer(CameraCheck.Answer.STOP, question.id) }, Modifier.weight(1f))
            PrimaryPillButton(tr("Ignore", "Ignorer"), { onAnswer(CameraCheck.Answer.IGNORE, question.id) }, Modifier.weight(1f))
        }
    })
}
