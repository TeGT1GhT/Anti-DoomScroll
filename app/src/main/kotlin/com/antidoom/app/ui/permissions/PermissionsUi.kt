package com.antidoom.app.ui.permissions

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.TriggerMode
import com.antidoom.app.domain.formatDuration
import com.antidoom.app.monitor.PermissionChecks
import com.antidoom.app.monitor.PermissionStatus
import com.antidoom.app.ui.components.plural
import com.antidoom.app.ui.theme.AppColors

/** Стан дозволів, що автоматично оновлюється на Lifecycle.Event.ON_RESUME. */
@Composable
fun rememberPermissionStatus(): MutableState<PermissionStatus> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(PermissionChecks.status(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        state.value = PermissionChecks.status(context)
    }
    return state
}

/** Панель «Необхідні дозволи» з поясненнями та кнопками переходу до системних налаштувань. */
@Composable
fun PermissionsPanel(status: PermissionStatus, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onRefresh()
        if (!granted) PermissionChecks.openNotificationSettings(context)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermissionRow(
            title = "Доступ до статистики використання",
            explanation = "Потрібен, щоб щосекунди визначати, який додаток відкрито, і рахувати час користування.",
            granted = status.usageAccess,
            required = true,
        ) { PermissionChecks.openUsageAccessSettings(context) }
        PermissionRow(
            title = "Показ поверх інших додатків",
            explanation = "Дозволяє відкрити екран свідомої паузи поверх обраного додатка, навіть коли «Протидумскролінгу» у фоні.",
            granted = status.overlay,
            required = true,
        ) { PermissionChecks.openOverlaySettings(context) }
        PermissionRow(
            title = "Дозвіл на сповіщення",
            explanation = "Показує постійне сповіщення про активний моніторинг і резервні нагадування про паузу.",
            granted = status.notifications,
            required = false,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                PermissionChecks.openNotificationSettings(context)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    explanation: String,
    granted: Boolean,
    required: Boolean,
    onGrant: () -> Unit,
) {
    val color = if (granted) AppColors.success else if (required) AppColors.error else AppColors.trivia
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 2.dp).size(26.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (granted) "✓" else "!", color = color, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                if (granted) "Надано" else if (required) "Не надано · обов'язковий" else "Не надано · рекомендований",
                style = MaterialTheme.typography.labelMedium,
                color = color,
            )
            Spacer(Modifier.height(2.dp))
            Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!granted) {
                Spacer(Modifier.height(6.dp))
                FilledTonalButton(onClick = onGrant, shape = RoundedCornerShape(14.dp)) { Text("Надати дозвіл") }
            }
        }
    }
}

/** Діалог із поясненням, чому потрібні дозволи. */
@Composable
fun PermissionsDialog(
    status: PermissionStatus,
    reason: String,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Необхідні дозволи") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                PermissionsPanel(status, onRefresh)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (status.requiredGranted) "Готово" else "Пізніше") }
        },
    )
}

/**
 * Картка з головним перемикачем «Захист активний». Перед увімкненням перевіряє,
 * чи обрано додатки та чи надано обов'язкові дозволи; інакше пояснює, що потрібно зробити.
 */
@Composable
fun ProtectionCard(
    settings: AppSettings,
    running: Boolean,
    monitoredCount: Int,
    onSetProtection: (Boolean) -> Unit,
    onOpenApps: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissionState = rememberPermissionStatus()
    val status = permissionState.value
    var showDialog by remember { mutableStateOf(false) }
    var pendingEnable by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionState.value = PermissionChecks.status(context)
    }

    fun enableNow() {
        onSetProtection(true)
        if (!status.notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Після повернення з системних налаштувань автоматично вмикаємо захист.
    LaunchedEffect(status, pendingEnable) {
        if (pendingEnable && status.requiredGranted) {
            pendingEnable = false
            showDialog = false
            enableNow()
        }
    }

    val active = settings.protectionEnabled
    val accent = if (active) AppColors.success else MaterialTheme.colorScheme.outline
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) AppColors.success.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🛡", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Захист активний", style = MaterialTheme.typography.titleMedium)
                    val modeText = when (settings.triggerMode) {
                        TriggerMode.ON_LAUNCH -> "при запуску"
                        TriggerMode.INTERVAL -> "після ${formatDuration(settings.intervalSeconds)}"
                    }
                    Text(
                        when {
                            active && running -> "Моніторинг: $monitoredCount ${plural(monitoredCount, "додаток", "додатки", "додатків")} · пауза $modeText"
                            active -> "Запуск служби моніторингу…"
                            else -> "Вимкнено — обрані додатки не відстежуються"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = active,
                    onCheckedChange = { on ->
                        when {
                            !on -> onSetProtection(false)
                            monitoredCount == 0 -> {
                                Toast.makeText(context, "Спочатку оберіть хоча б один додаток для моніторингу", Toast.LENGTH_LONG).show()
                                onOpenApps?.invoke()
                            }
                            !status.requiredGranted -> {
                                pendingEnable = true
                                showDialog = true
                            }
                            else -> enableNow()
                        }
                    },
                )
            }
            if (!status.requiredGranted) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "⚠ Не надано обов'язкові дозволи",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppColors.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showDialog = true }) { Text("Налаштувати") }
                }
            }
            if (onOpenApps != null) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onOpenApps, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("📱 Обрані додатки ($monitoredCount)")
                }
            }
        }
    }

    if (showDialog) {
        PermissionsDialog(
            status = status,
            reason = "Щоб «Протидумскролінгу» міг помітити запуск обраних додатків і показати свідому паузу поверх них, надайте такі дозволи:",
            onRefresh = { permissionState.value = PermissionChecks.status(context) },
            onDismiss = {
                showDialog = false
                if (!status.requiredGranted) pendingEnable = false
            },
        )
    }
}

internal val unusedColor = Color.Unspecified

