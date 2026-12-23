package auk.dialer.vroot

import android.app.Application
import auk.dialer.vroot.controller.BlockedCallWorker
import auk.dialer.vroot.controller.DebugCallTrace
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
        if (BuildConfig.DEBUG_TOOLS) DebugCallTrace.watch(this, get<FakeCalls>().askedAt)
        BlockedCallWorker.schedule(this, get())
    }
}
