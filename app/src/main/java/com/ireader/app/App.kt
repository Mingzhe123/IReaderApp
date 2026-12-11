package com.ireader.app

import android.app.Application
import com.ireader.app.data.BookRepository
import com.ireader.app.data.ReaderSettings

class App : Application() {

    val repository: BookRepository by lazy { BookRepository(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        ReaderSettings.init(this)
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
