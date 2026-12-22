package com.becommconcept.phototech.android

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** Écrans du système qui ont besoin de l'activité : choix d'un emplacement, empreinte, blocage des captures. */
class ActivityBridge(private val context: Context) {
    private var activity: ComponentActivity? = null
    private var documentLauncher: ActivityResultLauncher<String>? = null
    private var pendingDocument: CompletableDeferred<Uri?>? = null
    private var secure = false

    /** À appeler dans onCreate. Une demande en cours survit à une rotation de l'écran. */
    fun attach(activity: ComponentActivity) {
        this.activity = activity
        documentLauncher = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            pendingDocument?.complete(uri)
            pendingDocument = null
        }
        applySecure()
    }

    fun detach(activity: ComponentActivity) {
        if (this.activity !== activity) return
        this.activity = null
        documentLauncher = null
        if (activity.isFinishing) {
            pendingDocument?.complete(null)
            pendingDocument = null
        }
    }

    /** Demande où enregistrer un fichier ; null si l'utilisateur renonce. */
    suspend fun createDocument(name: String): Uri? = withContext(Dispatchers.Main) {
        val launcher = documentLauncher ?: return@withContext null
        pendingDocument?.complete(null)
        val deferred = CompletableDeferred<Uri?>()
        pendingDocument = deferred
        launcher.launch(name)
        deferred.await()
    }

    /** Masque l'écran dans les captures et dans la liste des applis récentes. */
    fun setSecure(value: Boolean) {
        secure = value
        applySecure()
    }

    private fun applySecure() {
        val window = activity?.window ?: return
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun biometricAvailable(): Boolean =
        context.getSystemService(BiometricManager::class.java)
            ?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Demande l'empreinte (ou le visage) et renvoie le chiffreur débloqué, ou null. */
    suspend fun authenticate(cipher: Cipher, title: String): Cipher? = withContext(Dispatchers.Main) {
        val host = activity ?: return@withContext null
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            fun finish(result: Cipher?) {
                if (cont.isActive) cont.resume(result)
            }
            BiometricPrompt.Builder(host)
                .setTitle(title)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Utiliser le code", host.mainExecutor) { _, _ -> finish(null) }
                .build()
                .authenticate(
                    BiometricPrompt.CryptoObject(cipher), signal, host.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                            finish(result.cryptoObject?.cipher)

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = finish(null)
                    },
                )
        }
    }
}
