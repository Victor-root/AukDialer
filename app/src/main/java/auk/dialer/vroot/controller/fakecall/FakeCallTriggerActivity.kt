package auk.dialer.vroot.controller.fakecall

import android.app.Activity
import android.os.Bundle
import org.koin.android.ext.android.get

/**
 * Asks for the fake call and closes without showing anything: what the launcher icon's shortcut and
 * Android's own accessibility shortcut (both volume buttons held) open.
 */
class FakeCallTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android's shortcut comes without an action, and after the service when that saw the buttons too.
        if (intent.action != null || !VolumeButtonsService.hasJustSeenBothHeld()) get<FakeCalls>().start()
        finish()
    }
}
