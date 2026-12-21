package com.becommconcept.phototech.android

import android.app.Activity
import android.app.PendingIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Affiche les demandes de confirmation du système (mise à la corbeille, restauration, effacement)
 * et attend la réponse de l'utilisateur.
 */
class MediaRequester {
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var pending: CompletableDeferred<Boolean>? = null

    /** À appeler dans onCreate de l'activité. */
    fun attach(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            pending?.complete(result.resultCode == Activity.RESULT_OK)
            pending = null
        }
    }

    fun detach() {
        launcher = null
        pending?.complete(false)
        pending = null
    }

    suspend fun request(intent: PendingIntent): Boolean = withContext(Dispatchers.Main) {
        val l = launcher ?: return@withContext false
        pending?.complete(false)
        val deferred = CompletableDeferred<Boolean>()
        pending = deferred
        l.launch(IntentSenderRequest.Builder(intent.intentSender).build())
        deferred.await()
    }
}
