package auk.dialer.vroot

import androidx.room.Room
import auk.dialer.vroot.modal.db.AukDatabase
import auk.dialer.vroot.controller.BackupViewModel
import auk.dialer.vroot.controller.BusyRedial
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.CallRecordingsViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.VoicemailViewModel
import auk.dialer.vroot.modal.`interface`.ICallLogRepository
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.modal.repository.CallLogRepository
import auk.dialer.vroot.modal.repository.ContactsRepository
import auk.dialer.vroot.modal.repository.VoicemailRepository
import auk.dialer.vroot.controller.callbubble.CallBubble
import auk.dialer.vroot.controller.fakecall.FakeCallAudio
import auk.dialer.vroot.controller.fakecall.FakeCalls
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    single {
        Room.databaseBuilder(
            androidContext(),
            AukDatabase::class.java,
            "auk_database"
        ).allowMainThreadQueries()
            // No destructive fallback: private contacts exist only in this database, and a version
            // bump without its Migration would silently erase them all on update. Each new version
            // must come with its Migration (see the exported schemas in app/schemas).
            .addMigrations(*AukDatabase.MIGRATIONS)
            .build()
    }
    single { get<AukDatabase>().privateContactDao() }
    single { auk.dialer.vroot.controller.util.NumberTagStore(get<AukDatabase>().numberTagDao()) }

    single<IContactsRepository> {
        ContactsRepository(androidContext(), get())
    }
    single<ICallLogRepository> {
        CallLogRepository(androidContext().contentResolver, androidContext(), get(), get<AukDatabase>().hiddenCallDao())
    }
    single<IVoicemailRepository> {
        VoicemailRepository(androidContext(), get())
    }
    single {
        PreferenceManager(androidContext())
    }
    single {
        LauncherIconManager(androidContext(), get())
    }
    single { CallBubble(androidContext(), get(), get()) }
    single { BusyRedial(androidContext(), get()) }
    single { FakeCalls(androidContext(), get()) }
    single { FakeCallAudio(androidContext(), get()) }
    viewModel { ContactsViewModel(get(), get(), androidContext().contentResolver) }
    viewModel { CallLogViewModel(get(), androidContext().contentResolver, get()) }
    viewModel { BackupViewModel(get(), get()) }
    viewModel { VoicemailViewModel(get(), androidContext().contentResolver, androidContext()) }
    viewModel { CallRecordingsViewModel(androidContext(), get(), get(), get()) }
}