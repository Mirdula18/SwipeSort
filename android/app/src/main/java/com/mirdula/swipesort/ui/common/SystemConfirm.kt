package com.mirdula.swipesort.ui.common

import android.app.Activity
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.mirdula.swipesort.data.media.ConfirmRequest
import com.mirdula.swipesort.data.media.MediaActions

/**
 * Shows Android's own confirmation dialog for [request] (move / trash / delete / restore)
 * and reports the answer. Nothing is changed unless the user confirms in that dialog.
 *
 * @param claim returns true the first time it is called for a request (prevents showing the
 *   same dialog twice, e.g. after the screen rotates).
 * @param onResult true = confirmed, false = cancelled (or the dialog could not be shown).
 */
@Composable
fun SystemConfirmEffect(
    request: ConfirmRequest?,
    actions: MediaActions,
    claim: (token: Int) -> Boolean,
    onResult: (Boolean) -> Unit,
) {
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        currentOnResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(request?.token) {
        val current = request ?: return@LaunchedEffect
        if (!claim(current.token)) return@LaunchedEffect
        try {
            launcher.launch(IntentSenderRequest.Builder(actions.intentSender(current)).build())
        } catch (e: Exception) {
            Log.w("SwipeSort", "Could not show the system confirmation dialog", e)
            currentOnResult(false)
        }
    }
}
