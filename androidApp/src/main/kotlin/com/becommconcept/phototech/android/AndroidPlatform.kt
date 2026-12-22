package com.becommconcept.phototech.android

import com.becommconcept.phototech.BuildConfig
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import com.becommconcept.phototech.domain.PlatformActions
import com.becommconcept.phototech.domain.ShareTarget
import com.becommconcept.phototech.model.AppSettings
import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.Photo
import java.util.Calendar

class AndroidPlatform(private val context: Context, private val bridge: ActivityBridge) : PlatformActions {
    /** Branché par MainActivity : lance la demande de permission d'accès aux photos. */
    var photoAccessRequester: (() -> Unit)? = null
    /** Branché par MainActivity : demande la permission de notification (Android 13 et plus). */
    var notificationRequester: (() -> Unit)? = null

    override val appVersion: String = BuildConfig.VERSION_NAME

    override val supportsManageMedia: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    override fun nowMillis(): Long = System.currentTimeMillis()

    override fun today(): Day = Calendar.getInstance().let {
        Day(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH))
    }

    override fun setSecure(secure: Boolean) = bridge.setSecure(secure)

    override fun requestPhotoAccess() {
        photoAccessRequester?.invoke()
    }

    override fun openAppSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun openManageMediaSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { openAppSettings() }
        }
    }

    override fun canManageMedia(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(context)

    private val sharer = Sharer(context)

    override suspend fun share(
        photos: List<Photo>, removeLocation: Boolean, reduced: Boolean, target: String?, onProgress: (Int, Float) -> Unit,
    ): Int = sharer.share(photos, removeLocation, reduced, target, onProgress)

    override fun shareTargets(preferDrive: Boolean, video: Boolean): List<ShareTarget> =
        runCatching { sharer.targets(preferDrive, video) }.getOrDefault(emptyList())

    /** Branchés par MainActivity : choix d'un fichier à créer ou à ouvrir. */
    var exportRequester: ((String, (Uri?) -> Unit) -> Unit)? = null
    var importRequester: (((Uri?) -> Unit) -> Unit)? = null

    override fun exportText(suggestedName: String, content: String, onDone: (Boolean) -> Unit) {
        val req = exportRequester ?: return onDone(false)
        req(suggestedName) { uri ->
            val ok = uri != null && runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(content.toByteArray()) }
            }.isSuccess
            onDone(ok)
        }
    }

    override fun importText(onResult: (String?) -> Unit) {
        val req = importRequester ?: return onResult(null)
        req { uri ->
            onResult(uri?.let { u ->
                runCatching { context.contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() } }.getOrNull()
            })
        }
    }

    override fun openMedia(photo: Photo) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(photo.uri), photo.mimeType.ifEmpty { "video/*" })
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun applyReminders(settings: AppSettings) {
        Reminders.schedule(context, settings.reminder)
        if (settings.reminder.days > 0) notificationRequester?.invoke()
    }
}
