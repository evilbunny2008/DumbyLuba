package fr.luba.poc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import fr.luba.poc.Clock
import fr.luba.poc.i18n.tr
import fr.luba.poc.protocol.RobotErrorCategory
import fr.luba.poc.protocol.RobotErrorReport
import fr.luba.poc.protocol.RobotErrorResponse
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * The robot's last error, over every screen of the pilot: code, time, meaning and advice, until dismissed or
 * [RobotErrorShown.SHOWN_MS] old. 2026-12-25, user: the mower's errors were not shown (a -1130 refusing a synced zone
 * was only in the log, and only the Telemetry page showed the last error).
 */
@Composable
fun RobotErrorBanner(report: RobotErrorReport?, modifier: Modifier = Modifier) {
    var dismissed by rememberSaveable { mutableLongStateOf(0L) }
    val now by produceState(Clock.now()) { while (true) { value = Clock.now(); delay(10.seconds) } }
    if (!RobotErrorShown.shown(report, dismissed, now)) return
    val r = report ?: return
    val info = r.info
    val serious = info.response == RobotErrorResponse.STOP || info.response == RobotErrorResponse.SAFETY
    val colors = MammotionColors
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.statusBarsPadding().padding(horizontal = Dimens.Md, vertical = Dimens.Sm).widthIn(max = 640.dp).fillMaxWidth()
        .background(if (serious) colors.DangerSoft else colors.WarningSoft, shape)
        .border(1.dp, if (serious) colors.Danger else colors.Warning, shape)
        .padding(start = Dimens.Md, top = Dimens.Sm, bottom = Dimens.Sm).testTag("robot-error-banner"),
        verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = if (serious) colors.Danger else colors.Warning,
            modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Column(Modifier.weight(1f).padding(start = Dimens.Sm)) {
            Text(tr("Robot error ${info.code} · ${Format.time(r.happenedAt)}", "Erreur robot ${info.code} · ${Format.time(r.happenedAt)}") +
                (if (r.earlier) tr(" (before the app connected)", " (avant la connexion de l'app)") else ""),
                style = MaterialTheme.typography.labelLarge, color = if (serious) colors.DangerDeep else colors.TextPrimary)
            Text(info.label, style = MaterialTheme.typography.bodyMedium, color = colors.TextPrimary)
            if (info.advice.isNotBlank()) Text(info.advice, style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
        }
        IconButton({ dismissed = r.receivedAt }) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Dismiss", "Masquer"), tint = colors.TextSecondary)
        }
    }
}

object RobotErrorShown {
    /** How long an error stays shown without being dismissed. */
    const val SHOWN_MS = 30 * 60_000L

    /**
     * [report] still to show at [nowMs]: not the one dismissed (by its reception time) and not [SHOWN_MS] old. Lift and
     * tilt codes are left out: the lift handling ([fr.luba.poc.diagnostics.LiftGuard]) resumes by itself once the robot
     * is back down, and only a lift it cannot clear reaches the user, through the held LIFTED alert and the resume panel
     * (2026-12-26: momentary lifts showed as red banners while the mowing carried on).
     */
    fun shown(report: RobotErrorReport?, dismissedReceivedAt: Long, nowMs: Long): Boolean =
        report != null && report.info.category != RobotErrorCategory.LIFT &&
            report.receivedAt != dismissedReceivedAt && nowMs - report.happenedAt <= SHOWN_MS
}
