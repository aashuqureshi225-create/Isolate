package io.github.isolate

import android.app.Application
import io.github.isolate.data.AppRepository

class IsolateApp : Application() {

    lateinit var repository: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = AppRepository(this)
        // Ensures bridge component + strict single-action filter are intact after app updates.
        repository.ensureOwnerSetup()
    }
}
