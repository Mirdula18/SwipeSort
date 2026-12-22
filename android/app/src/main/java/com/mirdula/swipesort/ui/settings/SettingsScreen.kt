package com.mirdula.swipesort.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mirdula.swipesort.data.prefs.AppliedStats
import com.mirdula.swipesort.data.prefs.SettingsStore
import com.mirdula.swipesort.debug.SeedTestPhotos
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatSize
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsStore,
    versionName: String,
    keptCount: suspend () -> Int,
    onResetReviewed: suspend () -> Unit,
    onOpenTrash: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val haptics by settings.hapticsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val includeVideos by settings.includeVideos.collectAsStateWithLifecycle(initialValue = true)
    val permanent by settings.deletePermanently.collectAsStateWithLifecycle(initialValue = false)
    val stats by settings.stats.collectAsStateWithLifecycle(initialValue = AppliedStats())

    var kept by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { kept = keptCount() }

    // "Media management" special access (Android 12+). Re-checked when coming back from system settings.
    var canManageMedia by remember { mutableStateOf(checkManageMedia(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canManageMedia = checkManageMedia(context) }

    var seeding by remember { mutableStateOf(false) }
    var seedMessage by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var resetDone by remember { mutableStateOf(false) }
    var confirmPermanent by remember { mutableStateOf(false) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset reviewed photos?") },
            text = {
                Text(
                    "Every photo you kept will be shown again in the swipe stack. " +
                        "No photo is changed or deleted, and photos marked to delete stay marked.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        scope.launch {
                            onResetReviewed()
                            resetDone = true
                            kept = keptCount()
                        }
                    },
                ) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }

    if (confirmPermanent) {
        AlertDialog(
            onDismissRequest = { confirmPermanent = false },
            title = { Text("Delete permanently?") },
            text = {
                Text(
                    "With this on, photos you delete are gone for good as soon as you confirm " +
                        "Apply. They do NOT go to the trash and can't be restored.\n\n" +
                        "Leave it off unless you really need the space immediately.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmPermanent = false
                        scope.launch { settings.setDeletePermanently(true) }
                    },
                ) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { confirmPermanent = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SwitchItem(
                title = "Vibration (haptics)",
                subtitle = "A small tick when a card crosses the line and when it flies off.",
                checked = haptics,
                onChange = { scope.launch { settings.setHapticsEnabled(it) } },
            )
            SwitchItem(
                title = "Include videos",
                subtitle = "Off = the swipe stack shows photos only.",
                checked = includeVideos,
                onChange = { scope.launch { settings.setIncludeVideos(it) } },
            )
            HorizontalDivider()

            SwitchItem(
                title = "Delete permanently",
                subtitle = if (permanent) {
                    "ON: deleted photos are gone for good and can't be restored."
                } else {
                    "Off (recommended): deleted photos go to the Android trash for about 30 days."
                },
                checked = permanent,
                onChange = { turnOn ->
                    if (turnOn) confirmPermanent = true else scope.launch { settings.setDeletePermanently(false) }
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingsItem(
                    title = "Skip confirmation dialogs",
                    subtitle = if (canManageMedia) {
                        "On: Android no longer asks before SwipeSort applies your queue. " +
                            "Tap to change this in Android settings."
                    } else {
                        "Optional. Opens Android's \"Media management\" page, where you can let " +
                            "SwipeSort apply your queue without Android asking each time. " +
                            "Off is safer."
                    },
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_MANAGE_MEDIA,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            // Some phones don't have the per-app page: open the general list.
                            context.startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA))
                        }
                    },
                )
            }
            SettingsItem(
                title = "Trash (restore)",
                subtitle = "Photos you deleted with SwipeSort in the last 30 days. " +
                    "You can bring them back from here.",
                onClick = onOpenTrash,
            )
            SettingsItem(
                title = "Reset reviewed photos",
                subtitle = if (resetDone) {
                    "Done. All kept photos will appear again."
                } else {
                    "All kept photos will appear again in the swipe stack."
                },
                onClick = { confirmReset = true },
            )
            HorizontalDivider()

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(text = "Stats (all time)", style = MaterialTheme.typography.titleMedium)
                val reviewed = kept + stats.deleted + stats.moved
                StatRow("Reviewed", formatCount(reviewed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                StatRow("Kept", formatCount(kept))
                StatRow("Deleted", formatCount(stats.deleted.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                StatRow("Moved", formatCount(stats.moved.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                StatRow("Space freed", formatSize(context, stats.freedBytes))
            }
            HorizontalDivider()

            if (SeedTestPhotos.available) {
                SettingsItem(
                    title = "Seed 40 test photos",
                    subtitle = when {
                        seeding -> "Creating test photos…"
                        seedMessage != null -> seedMessage!!
                        else -> "Debug only. Adds 40 coloured, numbered pictures (dated over the " +
                            "last months) to the album \"SwipeSortTest\"."
                    },
                    enabled = !seeding,
                    onClick = {
                        seeding = true
                        scope.launch {
                            val added = SeedTestPhotos.seed(context.applicationContext, 40)
                            seedMessage = "Added $added test photos to the album \"SwipeSortTest\"."
                            seeding = false
                        }
                    },
                )
                HorizontalDivider()
            }
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(text = "Support SwipeSort", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "SwipeSort is free, with no ads. If it helped you, a coffee keeps the updates coming.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                SupportButton(onClick = { openInBrowser(context, SUPPORT_URL) })
            }
            HorizontalDivider()
            SettingsItem(
                title = "Privacy policy",
                subtitle = "Opens in your browser.",
                onClick = { openInBrowser(context, PRIVACY_URL) },
            )
            HorizontalDivider()
            SettingsItem(
                title = "Help and support",
                subtitle = "Questions, and how to contact us. Opens in your browser.",
                onClick = { openInBrowser(context, HELP_URL) },
            )
            HorizontalDivider()
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(text = "About", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "SwipeSort $versionName\n\n" +
                        "Privacy: SwipeSort works fully offline. It has no internet permission, " +
                        "no ads and no analytics. Your photos never leave your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val SUPPORT_URL = "https://www.buymeacoffee.com/joedanields"
private const val PRIVACY_URL = "https://www.mecxn.in/utilities/swipesort/privacy"
private const val HELP_URL = "https://www.mecxn.in/utilities/swipesort/support"

/**
 * Opens [url] in the phone's browser. The app itself never goes online (no INTERNET permission):
 * the browser loads the page and handles the payment.
 */
private fun openInBrowser(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No web browser found on this phone.", Toast.LENGTH_LONG).show()
    }
}

/** Same look as the Buy Me a Coffee button (black, white outline and text, Bree-style bold), drawn by the app. */
@Composable
private fun SupportButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black)
            .border(1.dp, Color.White, RoundedCornerShape(10.dp))
            .clickable(onClickLabel = "Open the Buy Me a Coffee page", onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "😇", fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Fuel the next update",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif,
        )
    }
}

private fun checkManageMedia(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(context)

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        // The whole row is the switch for TalkBack; this one is only the picture.
        Switch(checked = checked, onCheckedChange = null)
    }
}
