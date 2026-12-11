package fr.luba.poc.vision

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import fr.luba.poc.i18n.I18n
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.FullScreenPage
import fr.luba.poc.ui.components.InfoNote
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Camera stop photos received from the gateway, most recent first; tap one to see it full width, delete one or all. */
@Composable
fun VisionPhotosPage(onClose: () -> Unit) {
    val store = VisionPhotos.store ?: return
    val count by store.count.collectAsState()
    var photos by remember { mutableStateOf(store.list()) }
    LaunchedEffect(count) { photos = withContext(Dispatchers.IO) { store.list() } }
    var shown by remember { mutableStateOf<VisionStopPhoto?>(null) }
    val format = remember { SimpleDateFormat("d MMM HH:mm:ss", if (I18n.french) Locale.FRANCE else Locale.ENGLISH) }
    FullScreenPage(tr("Camera stop photos", "Photos d'arrêt caméra"), onClose = { if (shown != null) shown = null else onClose() },
        subtitle = "${photos.size}") {
        val open = shown
        if (open != null) Column(Modifier.fillMaxSize().padding(Dimens.Lg), verticalArrangement = Arrangement.spacedBy(Dimens.Md)) {
            Text("${format.format(Date(open.at))} · ${VisionPhotoStore.describe(open)}", style = MaterialTheme.typography.bodyMedium)
            Photo(open, 1600, Modifier.fillMaxWidth(), ContentScale.FillWidth)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Back", "Retour"), { shown = null }, Modifier.weight(1f))
                SecondaryPillButton(tr("Delete", "Supprimer"), { store.delete(open); shown = null }, Modifier.weight(1f))
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = Dimens.Lg), verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            item {
                InfoNote(tr("Each time the gateway's camera watch stops the robot, the frame it stopped on is kept here with what it saw boxed in red (last ${VisionPhotoStore.MAX_PHOTOS}).",
                    "Chaque fois que la surveillance caméra de la passerelle arrête le robot, l'image de l'arrêt est gardée ici, avec ce qu'elle a vu encadré en rouge (${VisionPhotoStore.MAX_PHOTOS} dernières)."))
            }
            if (photos.isEmpty()) item { Text(tr("No photo yet.", "Aucune photo pour l'instant."), color = MammotionColors.TextSecondary) }
            items(photos, key = { it.file.name }) { p ->
                Row(Modifier.fillMaxWidth().clickable { shown = p }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                    Photo(p, 320, Modifier.width(120.dp).height(68.dp), ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        Text(format.format(Date(p.at)), style = MaterialTheme.typography.bodyMedium)
                        Text(VisionPhotoStore.describe(p), style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
                    }
                }
            }
            if (photos.isNotEmpty()) item {
                SecondaryPillButton(tr("Delete all", "Tout supprimer"), { store.deleteAll() }, Modifier.fillMaxWidth().padding(vertical = Dimens.Md))
            }
        }
    }
}

@Composable
private fun Photo(photo: VisionStopPhoto, maxWidth: Int, modifier: Modifier, scale: ContentScale) {
    val bitmap by produceState<ImageBitmap?>(null, photo.file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(photo.file.path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
                BitmapFactory.decodeFile(photo.file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it, contentDescription = null, modifier = modifier, contentScale = scale) }
}
