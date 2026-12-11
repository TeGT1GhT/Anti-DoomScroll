package com.antidoom.app.ui.apps

import android.app.Application
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppSettings
import com.antidoom.app.monitor.InstalledApp
import com.antidoom.app.monitor.InstalledApps
import com.antidoom.app.monitor.MonitorController
import com.antidoom.app.monitor.MonitorState
import com.antidoom.app.monitor.PermissionChecks
import com.antidoom.app.ui.components.EmptyState
import com.antidoom.app.ui.components.Pill
import com.antidoom.app.ui.components.ScreenHeader
import com.antidoom.app.ui.components.plural
import com.antidoom.app.ui.permissions.PermissionsDialog
import com.antidoom.app.ui.permissions.ProtectionCard
import com.antidoom.app.ui.permissions.rememberPermissionStatus
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as AntiDoomApp).repository

    val settings: StateFlow<AppSettings> = repo.settings
    val monitored: StateFlow<Set<String>> = repo.monitoredPackages
    val running: StateFlow<Boolean> = MonitorState.running

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _apps.value = InstalledApps.load(getApplication())
            _loading.value = false
        }
    }

    fun setMonitored(packageName: String, enabled: Boolean) {
        repo.setMonitored(packageName, enabled)
    }

    fun setProtection(enabled: Boolean) {
        repo.updateSettings { it.copy(protectionEnabled = enabled) }
        val app = getApplication<Application>()
        if (enabled) MonitorController.start(app) else MonitorController.stop(app)
    }
}

/** Екран «Обрані додатки»: вибір встановлених додатків для реального моніторингу та переривань. */
@Composable
fun AppsScreen(viewModel: AppsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val monitored by viewModel.monitored.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()

    val permissionState = rememberPermissionStatus()
    val permStatus = permissionState.value
    var showPermissionsDialog by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }

    val filtered = remember(apps, query, monitored) {
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) {
            apps
        } else {
            apps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        matched.sortedWith(compareByDescending<InstalledApp> { it.packageName in monitored }.thenBy { it.label.lowercase() })
    }

    fun onToggleApp(pkg: String, enable: Boolean) {
        viewModel.setMonitored(pkg, enable)
        if (enable && !permStatus.requiredGranted) {
            showPermissionsDialog = true
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                "Обрані додатки",
                "Увімкніть моніторинг для додатків, у яких ви схильні бездумно скролити",
                Modifier.padding(horizontal = 0.dp),
            )
        }

        item {
            ProtectionCard(
                settings = settings,
                running = running,
                monitoredCount = monitored.size,
                onSetProtection = viewModel::setProtection,
                onOpenApps = null,
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                singleLine = true,
                placeholder = { Text("🔍 Пошук за назвою або пакетом…") },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        TextButton(onClick = { query = "" }) { Text("Очистити") }
                    }
                },
            )
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Обрано: ${monitored.size} ${plural(monitored.size, "додаток", "додатки", "додатків")} · Усього: ${apps.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = viewModel::refresh) { Text("Оновити") }
            }
        }

        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text("Завантаження списку додатків…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                EmptyState(
                    if (query.isNotEmpty()) "Нічого не знайдено за запитом «$query»."
                    else "Не вдалося знайти встановлені додатки."
                )
            }
        } else {
            items(filtered, key = { it.packageName }) { app ->
                val checked = app.packageName in monitored
                AppRow(app = app, checked = checked, onToggle = { onToggleApp(app.packageName, it) })
            }
        }
    }

    if (showPermissionsDialog) {
        PermissionsDialog(
            status = permStatus,
            reason = "Ви обрали додаток для моніторингу. Щоб «Протидумскролінгу» міг відстежувати його запуск та відкривати екран паузи поверх нього, надайте необхідні системні дозволи:",
            onRefresh = { permissionState.value = PermissionChecks.status(context) },
            onDismiss = { showPermissionsDialog = false },
        )
    }
}

@Composable
private fun AppRow(app: InstalledApp, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onToggle(!checked) },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        app.label.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (checked) {
                        Spacer(Modifier.width(8.dp))
                        Pill("Моніторинг", AppColors.success)
                    }
                }
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = onToggle)
        }
    }
}

