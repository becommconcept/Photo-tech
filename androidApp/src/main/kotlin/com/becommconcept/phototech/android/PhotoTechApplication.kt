package com.becommconcept.phototech.android

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.becommconcept.phototech.domain.AppController

class PhotoTechApplication : Application(), SingletonImageLoader.Factory {
    lateinit var mediaRequester: MediaRequester
        private set
    lateinit var bridge: ActivityBridge
        private set
    lateinit var platform: AndroidPlatform
        private set
    lateinit var vault: AndroidVaultStore
        private set
    lateinit var controller: AppController
        private set

    override fun onCreate() {
        super.onCreate()
        mediaRequester = MediaRequester()
        bridge = ActivityBridge(this)
        platform = AndroidPlatform(this, bridge)
        val writer = MediaWriter(this)
        vault = AndroidVaultStore(this, bridge, writer)
        controller = AppController(
            library = AndroidPhotoLibrary(this, mediaRequester),
            settingsStore = PrefsSettingsStore(this),
            tagStore = FileTagStore(this),
            albumStore = FileAlbumStore(this),
            personStore = FilePersonStore(this),
            platform = platform,
            editor = AndroidPhotoEditor(this, writer),
            backupTool = ZipBackup(this, bridge, writer),
            vault = vault,
        )
        Reminders.createChannel(this)
        AnalysisWorker.schedulePeriodic(this)
    }

    /** Chargeur d'images commun, capable d'afficher une image de chaque vidéo. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
}
