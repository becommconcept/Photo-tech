package com.becommconcept.phototech.android

import android.app.Application
import com.becommconcept.phototech.domain.AppController

class PhotoTechApplication : Application() {
    lateinit var mediaRequester: MediaRequester
        private set
    lateinit var platform: AndroidPlatform
        private set
    lateinit var controller: AppController
        private set

    override fun onCreate() {
        super.onCreate()
        mediaRequester = MediaRequester()
        platform = AndroidPlatform(this)
        controller = AppController(
            library = AndroidPhotoLibrary(this, mediaRequester),
            settingsStore = PrefsSettingsStore(this),
            tagStore = FileTagStore(this),
            albumStore = FileAlbumStore(this),
            personStore = FilePersonStore(this),
            platform = platform,
        )
        Reminders.createChannel(this)
    }
}
