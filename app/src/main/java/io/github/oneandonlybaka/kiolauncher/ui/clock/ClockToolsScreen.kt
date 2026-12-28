// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.Tone
import io.github.oneandonlybaka.kiolauncher.music.MusicLibrary
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCenter
import java.time.LocalDateTime

/** A new alarm is offered for this many hours from now, on the full hour. */
private const val NEW_ALARM_HOURS_AHEAD = 8L

/** The page for alarms (left) and timers (right), with large controls for use at arm's length. */
@Composable
fun ClockToolsScreen(alarms: AlarmCenter, timers: TimerCenter, sleep: SleepTimer, tones: List<Tone>, music: MusicLibrary, onBack: () -> Unit) {
    val alarmList by alarms.alarms.collectAsState()
    val timerList by timers.timers.collectAsState()
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var vacation by remember { mutableStateOf(false) }
    val tick by rememberNow()
    val now = remember(tick) { System.currentTimeMillis() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp)) {
            ToolsTitle(onBack)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                AlarmList(
                    alarms = alarmList,
                    now = tick,
                    onNew = {
                        val soon = LocalDateTime.now().plusHours(NEW_ALARM_HOURS_AHEAD)
                        editing = Alarm(id = alarms.newId(), hour = soon.hour, minute = 0)
                        editingIsNew = true
                    },
                    onVacation = { vacation = true },
                    onToggle = { alarm, enabled -> alarms.setEnabled(alarm.id, enabled) },
                    onEdit = {
                        editing = it
                        editingIsNew = false
                    },
                    modifier = Modifier.weight(1f),
                )
                TimerList(timers = timerList, now = now, center = timers, sleep = sleep, modifier = Modifier.weight(1f))
            }
        }

        if (vacation) {
            BackHandler { vacation = false }
            VacationPage(
                alarms = alarmList.filter { it.repeating },
                onSave = { ids, pause ->
                    alarms.setPause(ids, pause)
                    vacation = false
                },
                onCancel = { vacation = false },
            )
        }

        editing?.let { alarm ->
            BackHandler { editing = null }
            AlarmEditor(
                initial = alarm,
                isNew = editingIsNew,
                tones = tones,
                music = music,
                onSave = {
                    alarms.upsert(it)
                    editing = null
                },
                onDelete = {
                    alarms.delete(alarm.id)
                    editing = null
                },
                onCancel = { editing = null },
            )
        }
    }
}

@Composable
private fun ToolsTitle(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back), style = MaterialTheme.typography.titleMedium) }
        Text(
            stringResource(R.string.clock_tools),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

/** One half of the page: a list that scrolls by itself. */
@Composable
internal fun ToolsColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A page laid over the one it is placed in: it hides what is below and lets no touch through to it. */
@Composable
internal fun CoveringPage(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = null, indication = null) {},
        content = content,
    )
}
