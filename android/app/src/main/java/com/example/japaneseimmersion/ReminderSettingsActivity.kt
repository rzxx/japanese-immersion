package com.example.japaneseimmersion

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalTime

class ReminderSettingsActivity : ImmersionActivity() {
    private var reminders by mutableStateOf(ReminderPreferences())
    private var canNotify by mutableStateOf(false)
    private var permissionRequested by mutableStateOf(false)
    private var helpLanguageOverride by mutableStateOf<HelpLanguage?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reminders = ReadingReminders.read(this)
        helpLanguageOverride = HelpLanguage.readOverride(this)
        permissionRequested = savedInstanceState?.getBoolean(PERMISSION_REQUESTED) == true
        setContent {
            ImmersionTheme {
                ImmersionScreen(title = R.string.settings, onBack = ::finish) { ReminderControls() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        canNotify = ReadingReminders.canNotify(this)
        if (reminders.enabled) ReadingReminders.scheduleNext(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(PERMISSION_REQUESTED, permissionRequested)
        super.onSaveInstanceState(outState)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ReminderControls() {
        var showTimeInput by rememberSaveable { mutableStateOf(false) }
        var showHelpLanguage by rememberSaveable { mutableStateOf(false) }
        val systemLanguageLabel = stringResource(R.string.help_language_system, HelpLanguage.systemDefault(this).label)
        val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            canNotify = granted && ReadingReminders.canNotify(this)
            if (canNotify) save(reminders.copy(enabled = true))
        }
        val toggle: (Boolean) -> Unit = { checked ->
            when {
                !checked || canNotify -> save(reminders.copy(enabled = checked))
                Build.VERSION.SDK_INT >= 33 && !permissionRequested &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> {
                    permissionRequested = true
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                else -> openNotificationSettings()
            }
        }
        Column(
            modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimensionResource(R.dimen.reader_margin), vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection(title = R.string.hints, icon = R.drawable.ic_hint) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable { showHelpLanguage = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.help_language))
                    Text(
                        helpLanguageOverride?.label ?: systemLanguageLabel,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            SettingsSection(title = R.string.notifications, icon = R.drawable.ic_notifications) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .toggleable(value = reminders.enabled, role = Role.Switch, onValueChange = toggle)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.daily_reminder), modifier = Modifier.weight(1f))
                    Switch(checked = reminders.enabled, onCheckedChange = null)
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable { showTimeInput = true }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.reminder_time), modifier = Modifier.weight(1f))
                    Text(reminders.time.toString(), color = MaterialTheme.colorScheme.primary)
                }
                if (canNotify && reminders.enabled) {
                    TextButton(
                        onClick = { ReadingReminders.notify(this@ReminderSettingsActivity) },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Text(stringResource(R.string.test_reminder))
                    }
                } else if (!canNotify && (permissionRequested || reminders.enabled)) {
                    TextButton(onClick = ::openNotificationSettings, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.notification_settings))
                    }
                }
            }
        }
        if (showHelpLanguage) {
            AlertDialog(
                onDismissRequest = { showHelpLanguage = false },
                title = { Text(stringResource(R.string.help_language)) },
                text = {
                    Column(Modifier.selectableGroup()) {
                        for (language in listOf(null) + HelpLanguage.entries) {
                            val selected = helpLanguageOverride == language
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(selected = selected, role = Role.RadioButton) {
                                        HelpLanguage.saveOverride(this@ReminderSettingsActivity, language)
                                        helpLanguageOverride = language
                                        showHelpLanguage = false
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Text(language?.label ?: systemLanguageLabel)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showHelpLanguage = false }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        if (showTimeInput) {
            val time = rememberTimePickerState(reminders.time.hour, reminders.time.minute, is24Hour = true)
            AlertDialog(
                onDismissRequest = { showTimeInput = false },
                title = { Text(stringResource(R.string.reminder_time)) },
                text = { TimeInput(state = time) },
                dismissButton = {
                    TextButton(onClick = { showTimeInput = false }) { Text(stringResource(R.string.cancel)) }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            save(reminders.copy(time = LocalTime.of(time.hour, time.minute)))
                            showTimeInput = false
                        },
                    ) { Text(stringResource(R.string.save)) }
                },
            )
        }
    }

    private fun save(value: ReminderPreferences) {
        ReadingReminders.save(this, value)
        reminders = value
    }

    private fun openNotificationSettings() {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private companion object {
        const val PERMISSION_REQUESTED = "permission_requested"
    }
}

@Composable
private fun SettingsSection(title: Int, icon: Int, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(bottom = 4.dp)) {
            Row(
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = colors.primary)
                Text(
                    stringResource(title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primary,
                )
            }
            content()
        }
    }
}
