package auk.dialer.vroot.controller.fakecall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/** The end of a fake call's delay. */
class FakeCallReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) = get<FakeCalls>().ring()
}
