package com.antidoom.app.ui.settings

import android.Manifest
import android.app.Application
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.Difficulty
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.ThemeMode
import com.antidoom.app.data.TriggerMode
import com.antidoom.app.domain.formatDuration
import com.antidoom.app.monitor.MonitorController
import com.antidoom.app.monitor.MonitorState
import com.antidoom.app.monitor.PermissionChecks
import com.antidoom.app.notify.IntervalNotifier
import com.antidoom.app.ui.components.ScreenHeader
import com.antidoom.app.ui.components.SectionCard
import com.antidoom.app.ui.components.color
import com.antidoom.app.ui.permissions.PermissionsPanel
import com.antidoom.app.ui.permissions.ProtectionCard
import com.antidoom.app.ui.permissions.rememberPermissionStatus
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as AntiDoomApp).repository
    val settings: StateFlow<AppSettings> = repo.settings
    val monitored: StateFlow<Set<String>> = repo.monitoredPackages
    val running: StateFlow<Boolean> = MonitorState.running

    fun update(transform: (AppSettings) -> AppSettings) = repo.updateSettings(transform)

    fun setProtection(enabled: Boolean) {
        repo.updateSettings { it.copy(protectionEnabled = enabled) }
        val app = getApplication<Application>()
        if (enabled) MonitorController.start(app) else MonitorController.stop(app)
    }

    fun toggleCategory(category: TaskCategory): Boolean {
        val current = repo.settings.value.enabledCategories
        if (category in current && current.size == 1) return false
        repo.updateSettings { s ->
            s.copy(enabledCategories = if (category in current) current - category else current + category)
        }
        return true
    }

    fun seedDemo() = repo.seedDemoData()
    fun clearStats() = repo.clearStatistics()
}

/** Параметри персоналізації. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onTestTrigger: () -> Unit,
    onOpenApps: (() -> Unit)? = null,
    viewModel: SettingsViewModel = viewModel(),
) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val monitored by viewModel.monitored.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionState = rememberPermissionStatus()
    var confirmClear by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.update { it.copy(notificationsEnabled = granted) }
        permissionState.value = PermissionChecks.status(context)
        if (!granted) Toast.makeText(context, "Без дозволу сповіщення не надходитимуть", Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader("Параметри персоналізації", "Налаштуйте, коли і як застосунок перериває скролінг", Modifier.padding(horizontal = 0.dp)) }

        item {
            ProtectionCard(
                settings = s,
                running = running,
                monitoredCount = monitored.size,
                onSetProtection = viewModel::setProtection,
                onOpenApps = onOpenApps,
            )
        }

        item {
            SectionCard(title = "Необхідні дозволи", subtitle = "Системні дозволи для моніторингу та переривання реальних додатків") {
                PermissionsPanel(
                    status = permissionState.value,
                    onRefresh = { permissionState.value = PermissionChecks.status(context) },
                )
            }
        }

        item {
            SectionCard(title = "Тригер переривання", subtitle = "Етап 1 — коли з'являється пауза") {
                TriggerMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth().clickable { viewModel.update { it.copy(triggerMode = mode) } }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = s.triggerMode == mode, onClick = { viewModel.update { it.copy(triggerMode = mode) } })
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                            Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Інтервал користування: ${formatDuration(s.intervalSeconds)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (s.triggerMode == TriggerMode.INTERVAL) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                val presets = listOf(
                    15 to "15 сек (Тест)",
                    5 * 60 to "5 хв",
                    10 * 60 to "10 хв",
                    15 * 60 to "15 хв",
                    30 * 60 to "30 хв",
                    45 * 60 to "45 хв",
                    60 * 60 to "60 хв",
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (sec, label) ->
                        FilterChip(
                            selected = s.intervalSeconds == sec,
                            onClick = { viewModel.update { it.copy(intervalSeconds = sec) } },
                            enabled = s.triggerMode == TriggerMode.INTERVAL,
                            label = { Text(label) },
                        )
                    }
                }
                if (s.intervalSeconds >= 60) {
                    LabeledSlider(
                        label = "Точне налаштування (5–60 хв)",
                        valueText = "${(s.intervalSeconds / 60).coerceIn(5, 60)} хв",
                        value = (s.intervalSeconds / 60f).coerceIn(5f, 60f),
                        range = 5f..60f,
                        steps = 10,
                        enabled = s.triggerMode == TriggerMode.INTERVAL,
                    ) { v -> viewModel.update { it.copy(intervalSeconds = ((v / 5).roundToInt() * 5) * 60) } }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    "Тригер скролінгу стрічки",
                    "Переривати, коли ви скролите вбудовану стрічку",
                    s.feedTriggerEnabled,
                ) { v -> viewModel.update { it.copy(feedTriggerEnabled = v) } }
                LabeledSlider(
                    label = "Поріг скролінгу",
                    valueText = "${s.feedScrollSeconds} с",
                    value = s.feedScrollSeconds.toFloat(),
                    range = 3f..60f,
                    steps = 56,
                    enabled = s.feedTriggerEnabled,
                ) { v -> viewModel.update { it.copy(feedScrollSeconds = v.roundToInt()) } }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onTestTrigger, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Text("Тестувати тригер зараз")
                }
            }
        }

        item {
            SectionCard(title = "Активні типи завдань", subtitle = "Хоча б один тип має залишатися увімкненим") {
                TaskCategory.entries.forEach { c ->
                    val checked = c in s.enabledCategories
                    val toggle = {
                        if (!viewModel.toggleCategory(c)) {
                            Toast.makeText(context, "Потрібен щонайменше один тип завдань", Toast.LENGTH_SHORT).show()
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { toggle() })
                        Text(c.emoji, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.bodyLarge, color = if (checked) c.color() else MaterialTheme.colorScheme.onSurface)
                            Text(c.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Завдання") {
                LabeledSlider(
                    label = "Тривалість фізичних вправ",
                    valueText = "${s.exerciseDurationSec} с",
                    value = s.exerciseDurationSec.toFloat(),
                    range = 15f..60f,
                    steps = 8,
                ) { v -> viewModel.update { it.copy(exerciseDurationSec = (v / 5).roundToInt() * 5) } }
                Spacer(Modifier.height(12.dp))
                Text("Рівень складності", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Difficulty.entries.forEach { d ->
                        FilterChip(
                            selected = s.difficulty == d,
                            onClick = { viewModel.update { it.copy(difficulty = d) } },
                            label = { Text(d.label) },
                        )
                    }
                }
                Text(
                    when (s.difficulty) {
                        Difficulty.ADAPTIVE -> "Алгоритм сам підвищує або знижує рівень за вашою точністю та часом реакції."
                        Difficulty.EASY -> "Фіксований легкий рівень (1.5 з 5)."
                        Difficulty.MEDIUM -> "Фіксований середній рівень (3 з 5)."
                        Difficulty.HARD -> "Фіксований складний рівень (4.5 з 5)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(title = "Сигнали", subtitle = "Звукові, тактильні та візуальні підказки") {
                SwitchRow("Звукові сигнали", "Тони ToneGenerator при тригері та відповідях", s.soundEnabled) { v ->
                    viewModel.update { it.copy(soundEnabled = v) }
                }
                SwitchRow("Тактильний відгук", "Вібровідгук HapticFeedback", s.hapticEnabled) { v ->
                    viewModel.update { it.copy(hapticEnabled = v) }
                }
                SwitchRow("Візуальні підказки", "Пульсація та кольорові спалахи", s.visualCuesEnabled) { v ->
                    viewModel.update { it.copy(visualCuesEnabled = v) }
                }
                SwitchRow(
                    "Нагадування у фоні",
                    "Сповіщення, якщо інтервал минув, поки застосунок згорнуто",
                    s.notificationsEnabled,
                ) { v ->
                    if (v && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !IntervalNotifier.hasPermission(context)) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.update { it.copy(notificationsEnabled = v) }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Тема оформлення") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { i, mode ->
                        SegmentedButton(
                            selected = s.themeMode == mode,
                            onClick = { viewModel.update { it.copy(themeMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                        ) { Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Дані", subtitle = "Усі дані зберігаються лише на пристрої") {
                OutlinedButton(
                    onClick = {
                        viewModel.seedDemo()
                        Toast.makeText(context, "Додано демо-дані за 14 днів", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Заповнити демо-даними") }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Скинути статистику та профіль", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Скинути статистику?") },
            text = { Text("Історію переривань, адаптивний профіль і показники буде видалено. Параметри залишаться.") },
            confirmButton = {
                TextButton(onClick = { viewModel.clearStats(); confirmClear = false }) { Text("Скинути") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(valueText, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled)
    }
}
