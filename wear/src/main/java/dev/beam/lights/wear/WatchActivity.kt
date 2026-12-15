package dev.beam.lights.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.SplitToggleChip
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChipDefaults
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlin.math.abs

class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { BeamWatch() } }
    }

    override fun onStart() {
        super.onStart()
        WatchRepo.start(this)
    }

    override fun onStop() {
        WatchRepo.stop(this)
        super.onStop()
    }
}

private val Amber = Color(0xFFFFB547)

@Composable
private fun BeamWatch() {
    val nav = rememberSwipeDismissableNavController()
    SwipeDismissableNavHost(navController = nav, startDestination = "rooms") {
        composable("rooms") { RoomList(onOpen = { nav.navigate("room/$it") }) }
        composable("room/{id}") { entry ->
            RoomControl(entry.arguments?.getString("id").orEmpty())
        }
    }
}

@Composable
private fun RoomList(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val rooms by WatchRepo.rooms.collectAsState()
    val phone by WatchRepo.phoneConnected.collectAsState()
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text("Huelight", color = Amber, fontWeight = FontWeight.SemiBold) } }
            if (phone == false) {
                item {
                    Text(
                        "Phone not connected",
                        color = MaterialTheme.colors.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (rooms.isEmpty()) {
                item {
                    Text(
                        if (phone == false) "Open Huelight on your phone nearby." else "Create rooms in Huelight on your phone.",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.caption2,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                }
            }
            items(rooms, key = { it.id }) { room ->
                SplitToggleChip(
                    checked = room.on,
                    onCheckedChange = { WatchRepo.toggle(context, room) },
                    onClick = { onOpen(room.id) },
                    label = { Text(room.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (room.on) Color(room.color) else Color.DarkGray)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                when {
                                    !room.known -> "Tap to control"
                                    room.on -> "${room.percent}%"
                                    else -> "Off"
                                }
                            )
                        }
                    },
                    toggleControl = {
                        Icon(
                            imageVector = ToggleChipDefaults.switchIcon(room.on),
                            contentDescription = if (room.on) "On" else "Off",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * One room: big brightness ring. Turn the bezel / crown to dim, or use the buttons.
 */
@Composable
private fun RoomControl(id: String) {
    val context = LocalContext.current
    val rooms by WatchRepo.rooms.collectAsState()
    val room = rooms.firstOrNull { it.id == id }
    val focus = remember { FocusRequester() }
    var acc by remember { mutableFloatStateOf(0f) }

    if (room == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Room not found") }
        return
    }
    val pct = if (room.on) room.percent else 0
    val accent = if (room.on) Color(room.color) else Color.DarkGray

    Box(
        Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { e ->
                // Each bezel click / crown nudge = 5%. Clockwise brightens.
                acc += e.verticalScrollPixels
                val steps = (acc / 24f).toInt()
                if (steps != 0) {
                    acc -= steps * 24f
                    WatchRepo.nudge(context, id, steps * 5)
                } else if (abs(e.verticalScrollPixels) >= 24f) {
                    WatchRepo.nudge(context, id, if (e.verticalScrollPixels > 0) 5 else -5)
                }
                true
            }
            .focusRequester(focus)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = pct / 100f,
            modifier = Modifier.fillMaxSize().padding(4.dp),
            startAngle = 135f,
            endAngle = 45f,
            indicatorColor = accent,
            trackColor = Color.White.copy(alpha = 0.12f),
            strokeWidth = 10.dp,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                room.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.caption1,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Text(
                if (room.on) "$pct%" else "Off",
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (room.on) Color.White else Color.Gray,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { WatchRepo.nudge(context, id, -10) },
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
                ) { Text("–", fontSize = 20.sp) }
                Button(
                    onClick = { WatchRepo.toggle(context, room) },
                    colors = ButtonDefaults.buttonColors(backgroundColor = if (room.on) accent else Color(0xFF333038)),
                    modifier = Modifier.size(ButtonDefaults.DefaultButtonSize),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_power),
                        contentDescription = "Toggle",
                        tint = if (room.on) Color.Black else Color.White,
                    )
                }
                Button(
                    onClick = { WatchRepo.nudge(context, id, 10) },
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
                ) { Text("+", fontSize = 20.sp) }
            }
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
}
