package com.yazboz.sakiplayer

import android.app.Application
import com.yazboz.sakiplayer.data.EqualizerRepository
import com.yazboz.sakiplayer.data.LibraryRepository
import com.yazboz.sakiplayer.data.LyricsRepository
import com.yazboz.sakiplayer.data.db.SakiDatabase

/** Basit manuel DI kabı; küçük uygulama için Hilt/Koin'e gerek yok (hafiflik hedefi). */
class SakiApplication : Application() {

    lateinit var container: AppContainer
        private set

    companion object {
        lateinit var instance: SakiApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        instance = this
    }
}

/** Uygulama çapında bağımlılıkların tutulduğu yer. */
class AppContainer(context: Application) {
    private val db: SakiDatabase = SakiDatabase.build(context)
    val libraryRepository = LibraryRepository(context, db)
    val lyricsRepository = LyricsRepository(context)
    val equalizerRepository = EqualizerRepository(context)
}
