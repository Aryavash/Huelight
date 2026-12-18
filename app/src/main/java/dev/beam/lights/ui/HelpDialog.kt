package dev.beam.lights.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp

private val Faq = listOf(
    "My bulb doesn't show up when I search" to
        "Bulbs can only be paired while they're in pairing mode. That's a new or reset bulb for a few minutes after " +
        "you switch it on, or after \"Make visible\" in the Philips Hue app. Keep your phone close to the bulb, " +
        "switch it off and on again, then search. Scanning the QR code on the bulb is the most reliable way.",
    "My lights stopped responding (also from the watch or widgets)" to
        "Sometimes a bulb's Bluetooth gets stuck. Switch the lights off and on at the wall switch or power socket, " +
        "wait a few seconds, then try again. This resets the bulbs and almost always fixes it.",
    "A light says \"Not connected\"" to
        "Bluetooth only reaches about 10 metres and walls shorten that. Move closer, make sure the bulb has power " +
        "(the wall switch is on), then tap ⋮ next to the light and choose Reconnect. Still nothing? Switch it off " +
        "and on at the wall.",
    "Can a light be in more than one room?" to
        "Yes. A light can be in any number of rooms, so you can make a room like \"Downstairs\" that also covers " +
        "lights from other rooms.",
    "How do I change a room's colour or white tone?" to
        "Tap the room card on Home. Inside you'll find Colour, White and Effects. Turn off \"Moving all lights " +
        "together\" to adjust one bulb at a time.",
    "Why are widgets or tiles slow or showing old state?" to
        "Huelight disconnects from bulbs when it's closed, to save battery. Turn on Live mode in Settings to stay " +
        "connected, so widgets and Quick Settings tiles update and respond instantly.",
    "How do I add a widget?" to
        "Long-press an empty spot on your home screen, tap Widgets and find Huelight. Room controls handles one room, " +
        "Scene grid shows your scenes, and Shortcut is a single button that does what you choose. Change what they " +
        "show in Settings → Widgets; long-press a widget to change its room or action.",
    "Can I put widgets on my Samsung lock screen?" to
        "Yes, with Samsung's free Good Lock app (stock One UI only allows Samsung's own lock screen widgets). Install " +
        "Good Lock from the Galaxy Store, add the LockStar module and turn it on, edit the lock screen, tap Widgets and " +
        "pick a Huelight widget. Its buttons work without unlocking.",
    "How do I remove a bulb completely?" to
        "Tap ⋮ next to the light and choose Remove. To unpair it fully, also forget it in Android's Bluetooth settings.",
    "Do I need a Hue bridge?" to
        "No. Huelight talks to Hue Bluetooth bulbs directly from your phone.",
)

/** Help & FAQ: short answers to the questions people ask most, tap a question to expand it. */
@Composable
fun HelpDialog(onDismiss: () -> Unit, onShowGuide: () -> Unit, onStartTour: () -> Unit = onShowGuide) {
    var open by remember { mutableIntStateOf(-1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Help & FAQ") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(Faq) { i, (q, a) ->
                    val expanded = open == i
                    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { open = if (expanded) -1 else i }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(q, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Default.KeyboardArrowDown, if (expanded) "Collapse" else "Expand",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.rotate(turn),
                            )
                        }
                        AnimatedVisibility(expanded) {
                            Text(
                                a,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onStartTour) { Text("Take the tour") } },
    )
}
