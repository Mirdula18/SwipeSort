package com.mirdula.swipesort.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mirdula.swipesort.debug.SeedTestPhotos
import kotlinx.coroutines.launch

/** M1 version: debug test-photo seeding + privacy note. The real settings arrive in M5. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var seeding by remember { mutableStateOf(false) }
    var seedMessage by remember { mutableStateOf<String?>(null) }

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
            if (SeedTestPhotos.available) {
                SettingsItem(
                    title = "Seed 40 test photos",
                    subtitle = when {
                        seeding -> "Creating test photos…"
                        seedMessage != null -> seedMessage!!
                        else -> "Debug only. Adds 40 coloured, numbered pictures to the album " +
                            "\"SwipeSortTest\" so you can try the app without risking real photos."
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
            SettingsItem(
                title = "Privacy",
                subtitle = "SwipeSort works fully offline. It has no internet permission, " +
                    "no ads and no analytics. Your photos never leave your phone.",
                enabled = false,
                onClick = {},
            )
        }
    }
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    enabled: Boolean,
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
