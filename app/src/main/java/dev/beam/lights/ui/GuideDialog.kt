package dev.beam.lights.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.beam.lights.R
import kotlinx.coroutines.launch

private class GuidePage(
    val icon: @Composable () -> Painter,
    val accent: Color,
    val title: String,
    val body: String,
    val tips: List<String>,
)

private val GuidePages = listOf(
    GuidePage(
        icon = { painterResource(R.drawable.ic_bulb) },
        accent = Amber,
        title = "Welcome to Huelight",
        body = "Control your Hue Bluetooth bulbs directly from your phone. No bridge needed.",
        tips = listOf(
            "Use the tabs at the bottom to move between Home, Scenes and Lights",
            "Tap ⓘ at the top for help, or replay the tour from Settings",
        ),
    ),
    GuidePage(
        icon = { rememberVectorPainter(Icons.Default.Add) },
        accent = Color(0xFF64D2FF),
        title = "Add your lights",
        body = "Tap + at the top, or go to the Lights tab.",
        tips = listOf(
            "Scan the QR code on the bulb. It's the fastest way",
            "Or search for nearby bulbs that are in pairing mode",
            "Rename or remove a bulb from the ⋮ menu next to it",
        ),
    ),
    GuidePage(
        icon = { rememberVectorPainter(Icons.Default.Home) },
        accent = Color(0xFFFF9F6B),
        title = "Group them into rooms",
        body = "Rooms on Home let you control several lights at once.",
        tips = listOf(
            "Use the switch to turn a whole room on or off",
            "Slide the bar to dim or brighten the room",
            "Tap the room card for colour, white tones and effects",
        ),
    ),
    GuidePage(
        icon = { rememberVectorPainter(Icons.Default.Star) },
        accent = Color(0xFFD08CFF),
        title = "Save looks as scenes",
        body = "Set a room up the way you like it, then save it as a scene.",
        tips = listOf(
            "Tap \"Save scene\" in the Scenes tab or inside a room",
            "Tap a scene to bring that look back instantly",
            "Long-press a scene to delete it",
        ),
    ),
    GuidePage(
        icon = { rememberVectorPainter(Icons.Default.Settings) },
        accent = Color(0xFF7EE0A1),
        title = "Control from anywhere",
        body = "You can also control your lights without opening Huelight.",
        tips = listOf(
            "Add widgets: Room controls, a Scene grid, or a Shortcut button that does what you choose",
            "Customise what each widget shows in Settings → Widgets",
            "Set up Quick Settings tiles in the Settings tab",
            "Turn on Live mode in Settings to keep tiles and widgets updated instantly",
            "Next: a quick tour that points at each button on the real screens",
        ),
    ),
)

/** First-launch walkthrough of how Beam is laid out. Also opened from the ? button. */
@Composable
fun GuideDialog(onDone: () -> Unit, onStartTour: () -> Unit = onDone) {
    val pager = rememberPagerState { GuidePages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == GuidePages.lastIndex
    val accent by animateColorAsState(GuidePages[pager.currentPage].accent, label = "accent")

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.16f), Color.Transparent), endY = 520f))
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${pager.currentPage + 1} of ${GuidePages.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (last) Spacer(Modifier.height(48.dp)) else TextButton(onClick = onDone) { Text("Skip") }
            }

            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(400.dp)) { i ->
                GuidePageContent(GuidePages[i])
            }

            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = 20.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    repeat(GuidePages.size) { i ->
                        val active = i == pager.currentPage
                        val w by animateDpAsState(if (active) 22.dp else 8.dp, label = "dot")
                        Box(
                            Modifier
                                .height(8.dp)
                                .width(w)
                                .clip(CircleShape)
                                .background(if (active) accent else MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
                if (last) {
                    TextButton(onClick = onDone) { Text("Not now") }
                    Spacer(Modifier.width(4.dp))
                } else if (pager.currentPage > 0) {
                    TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) {
                        Text("Back")
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Button(
                    onClick = {
                        if (last) onStartTour() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    },
                ) { Text(if (last) "Show me around" else "Next") }
            }
        }
    }
}

@Composable
private fun GuidePageContent(page: GuidePage) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(page.accent.copy(alpha = 0.45f), page.accent.copy(alpha = 0.08f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(page.icon(), null, tint = page.accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(page.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            page.body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            page.tips.forEach { tip ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(page.accent)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
