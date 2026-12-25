package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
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
        Journal.note { "fake call: asked for by ${if (intent.action != null) "the icon's shortcut" else "Android's accessibility shortcut or a button of the phone"}" }
        if (intent.action != null || !VolumeButtonsService.hasJustSeenBothHeld()) {
            get<FakeCalls>().start()
        } else {
            Journal.note { "fake call: the volume buttons have just asked for it" }
        }
        finish()
    }
}
