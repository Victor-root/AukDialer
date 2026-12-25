package auk.dialer.vroot

import auk.dialer.vroot.controller.journal.Journal
import android.app.Application
import auk.dialer.vroot.controller.BlockedCallWorker
import auk.dialer.vroot.controller.fakecall.FakeCalls
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class AukApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@AukApp)
            modules(appModule)
        }
        Journal.start(this)
        get<FakeCalls>().noteOneMissed()
        BlockedCallWorker.schedule(this, get())
    }
}
