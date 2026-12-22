package com.becommconcept.phototech.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.becommconcept.phototech.domain.Tab
import com.becommconcept.phototech.model.AccessState
import com.becommconcept.phototech.ui.LocalPhotoMap
import com.becommconcept.phototech.ui.LocalVideoPlayer
import com.becommconcept.phototech.ui.PhotoTechApp
import androidx.compose.runtime.CompositionLocalProvider

class MainActivity : ComponentActivity() {

    private val app get() = application as PhotoTechApplication

    private val photoPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshAccess()
            if (app.controller.access.value != AccessState.NONE &&
                app.controller.settingsStore.settings.value.reminder.days > 0
            ) requestNotifications()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var fileCallback: ((android.net.Uri?) -> Unit)? = null
    private val createFileLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            fileCallback?.invoke(uri)
            fileCallback = null
        }
    private val openFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            fileCallback?.invoke(uri)
            fileCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        app.mediaRequester.attach(this)
        app.bridge.attach(this)
        app.platform.photoAccessRequester = ::requestPhotoAccess
        app.platform.notificationRequester = ::requestNotifications
        app.platform.exportRequester = { name, cb -> fileCallback = cb; createFileLauncher.launch(name) }
        app.platform.importRequester = { cb -> fileCallback = cb; openFileLauncher.launch(arrayOf("text/plain", "*/*")) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!app.controller.navigator.back()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        if (savedInstanceState == null) {
            // Premier lancement : programme les rappels selon le réglage enregistré.
            Reminders.schedule(this, app.controller.settingsStore.settings.value.reminder)
            handleIntent(intent)
        }

        setContent {
            CompositionLocalProvider(
                LocalPhotoMap provides { photos, onOpen -> OsmPhotoMap(photos, onOpen) },
                LocalVideoPlayer provides { source, playing, controls, onError, modifier ->
                    AndroidVideoPlayer(app.vault, source, playing, controls, onError, modifier)
                },
            ) {
                PhotoTechApp(app.controller)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(Reminders.EXTRA_OPEN_SORT, false) == true) {
            app.controller.navigator.selectTab(Tab.SORT)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAccess()
        Reminders.markOpened(this)
    }

    override fun onStop() {
        super.onStop()
        // Le coffre se referme dès que l'appli passe en arrière-plan.
        if (!isChangingConfigurations) app.controller.enrich.vault.lock()
        // Analyse pas finie : elle continuera appli fermée.
        if (app.controller.analysisRunning) AnalysisWorker.scheduleSoon(this)
    }

    override fun onDestroy() {
        if (app.platform.photoAccessRequester == ::requestPhotoAccess) app.platform.photoAccessRequester = null
        app.mediaRequester.detach()
        app.bridge.detach(this)
        super.onDestroy()
    }

    private fun granted(permission: String) =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun refreshAccess() {
        val access = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_MEDIA_IMAGES) ->
                AccessState.FULL
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_EXTERNAL_STORAGE) ->
                AccessState.FULL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> AccessState.PARTIAL
            else -> AccessState.NONE
        }
        // Mise à jour : l'accès aux photos était déjà donné, on demande une fois l'accès aux vidéos.
        val prefs = getSharedPreferences("permissions", MODE_PRIVATE)
        if (access == AccessState.FULL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !granted(Manifest.permission.READ_MEDIA_VIDEO) && !prefs.getBoolean("askedVideos", false)
        ) {
            prefs.edit().putBoolean("askedVideos", true).apply()
            photoPermissionLauncher.launch(arrayOf(Manifest.permission.READ_MEDIA_VIDEO))
        }
        // Avec un accès partiel, l'utilisateur choisit lui-même photos et vidéos : rien à signaler.
        val videos = access != AccessState.FULL || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            granted(Manifest.permission.READ_MEDIA_VIDEO)
        app.controller.onAccessChanged(access, videos)
    }

    private fun requestPhotoAccess() {
        val prefs = getSharedPreferences("permissions", MODE_PRIVATE)
        val main = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
        // Refusée deux fois : Android ne réaffiche plus la demande, on ouvre les réglages de l'appli.
        if (prefs.getBoolean("askedPhotos", false) && !granted(main) &&
            app.controller.access.value == AccessState.NONE &&
            !shouldShowRequestPermissionRationale(main)
        ) {
            app.platform.openAppSettings()
            return
        }
        prefs.edit().putBoolean("askedPhotos", true).putBoolean("askedVideos", true).apply()
        val permissions = buildList {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    add(Manifest.permission.READ_MEDIA_IMAGES)
                    add(Manifest.permission.READ_MEDIA_VIDEO)
                    add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    add(Manifest.permission.READ_MEDIA_IMAGES)
                    add(Manifest.permission.READ_MEDIA_VIDEO)
                }
                else -> add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            // Sans cette permission, Android efface les coordonnées GPS à la lecture des photos.
            add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
        photoPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !granted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
