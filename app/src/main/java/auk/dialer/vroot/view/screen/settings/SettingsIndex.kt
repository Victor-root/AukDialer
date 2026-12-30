package auk.dialer.vroot.view.screen.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PhoneCallback
import androidx.compose.material.icons.automirrored.outlined.PhoneMissed
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.SheetFromTopIcon
import com.ramcosta.composedestinations.generated.destinations.*
import com.ramcosta.composedestinations.spec.DirectionDestinationSpec

/**
 * A page of the settings, and the one that leads to it: the path a search result shows. [ownIconSeed]
 * is the hue its icons take when each section has its own; a page without one takes its parent's.
 */
enum class SettingsPage(@get:StringRes val title: Int, val parent: SettingsPage?, private val ownIconSeed: Int? = null) {
    Main(R.string.settings_title, null, 0xFFE91E63.toInt()),
    Interface(R.string.settings_interface_headline, Main, 0xFF673AB7.toInt()),
    NavigationBar(R.string.settings_bottom_nav_title, Interface),
    NavigationStyles(R.string.settings_navigation_styles, Interface),
    Sound(R.string.settings_sound_vibration_headline, Main, 0xFFFF9800.toInt()),
    Calls(R.string.settings_call_settings_headline, Main, 0xFF4CAF50.toInt()),
    SpeedDial(R.string.settings_call_speed_dial, Calls),
    CallButtons(R.string.settings_call_buttons, Calls),
    Recording(R.string.settings_call_recording, Main, 0xFFD32F2F.toInt()),
    Voicemail(R.string.settings_call_voicemail, Main, 0xFF2196F3.toInt()),
    FakeCall(R.string.fake_call_title, Main, 0xFF9C27B0.toInt()),
    Blocked(R.string.settings_blocked_numbers_headline, Main, 0xFFFF5722.toInt()),
    Backup(R.string.settings_backup_restore_headline, Main, 0xFF009688.toInt()),
    PrivateContacts(R.string.settings_manage_private_contacts, Main, 0xFF3F51B5.toInt()),
    Visibility(R.string.settings_manage_visibility, Main, 0xFF00BCD4.toInt()),
    About(R.string.settings_about_headline, Main, 0xFF607D8B.toInt());

    val iconSeed: Int get() = ownIconSeed ?: parent!!.iconSeed

    /** Null for the settings' first page, where the search itself is. */
    val destination: DirectionDestinationSpec?
        get() = when (this) {
            Main -> null
            Interface -> InterfaceScreenDestination
            NavigationBar -> BottomNavScreenDestination
            NavigationStyles -> NavigationStylesScreenDestination
            Sound -> SoundVibrationScreenDestination
            Calls -> CallAccountsScreenDestination
            SpeedDial -> SpeedDialScreenDestination
            CallButtons -> CallButtonsScreenDestination
            FakeCall -> FakeCallScreenDestination
            Recording -> CallRecordingSettingsScreenDestination
            Voicemail -> VoicemailScreenDestination
            Blocked -> BlockedNumbersScreenDestination
            Backup -> BackupRestoreScreenDestination
            PrivateContacts -> PrivateContactsScreenDestination
            Visibility -> ContactVisibilityScreenDestination
            About -> AboutScreenDestination
        }
}

/** What has to be there for a setting to be shown at all. */
enum class SettingRequirement { NotDefaultDialer, SimCards, SeveralSimCards, Glass }

/**
 * A setting as the search finds it: the row titled [title] on [page], or the [page] itself with
 * [isPage]. [keywords] are texts behind the row that should lead to it, such as its choices. A row
 * that only shows once another is turned on names it in [shownBy], which then stands in for it.
 */
class SettingEntry(
    @get:StringRes val title: Int,
    @get:StringRes val supporting: Int?,
    val icon: ImageVector,
    val page: SettingsPage,
    val isPage: Boolean = false,
    val keywords: List<Int> = emptyList(),
    @get:StringRes val shownBy: Int? = null,
    val requires: SettingRequirement? = null
)

/** Every setting, in the order of the pages. A test checks that no row of the settings is left out. */
val SettingsIndex: List<SettingEntry> by lazy {
    buildList {
        fun page(page: SettingsPage, supporting: Int, icon: ImageVector, vararg keywords: Int) =
            add(SettingEntry(page.title, supporting, icon, page, isPage = true, keywords = keywords.toList()))

        page(SettingsPage.Interface, R.string.settings_interface_supporting, Icons.Outlined.Palette)
        with(SettingsPage.Interface) {
            add(SettingEntry(R.string.settings_interface_primary_color, R.string.settings_interface_primary_color_supporting, Icons.Outlined.ColorLens, this, keywords = listOf(R.string.settings_interface_material_you, R.string.settings_interface_apply_color_to_icon)))
            add(SettingEntry(R.string.settings_interface_app_icon_color, R.string.settings_interface_app_icon_color_supporting, Icons.Outlined.ColorLens, this, shownBy = R.string.settings_interface_primary_color))
            add(SettingEntry(R.string.settings_interface_vivid_colors, R.string.settings_interface_vivid_colors_supporting, Icons.Outlined.InvertColors, this))
            add(SettingEntry(R.string.settings_interface_settings_icon_colors, R.string.settings_interface_settings_icon_colors_supporting, Icons.Outlined.FormatPaint, this, keywords = listOf(R.string.number_tag_color_default, R.string.settings_interface_settings_icon_colors_section)))
            add(SettingEntry(R.string.settings_interface_call_button_color, R.string.settings_interface_call_button_color_supporting, Icons.Outlined.Call, this, keywords = listOf(R.string.number_tag_color_default)))
            add(SettingEntry(R.string.settings_interface_amoled, R.string.settings_interface_amoled_supporting, Icons.Outlined.DarkMode, this))
            add(SettingEntry(R.string.settings_interface_edge_to_edge, R.string.settings_interface_edge_to_edge_supporting, Icons.Outlined.Fullscreen, this))
            add(SettingEntry(R.string.settings_interface_hide_header, R.string.settings_interface_hide_header_supporting, Icons.Outlined.VerticalAlignTop, this))
            add(SettingEntry(R.string.settings_interface_bar_accent, R.string.settings_interface_bar_accent_supporting, Icons.Outlined.FormatColorFill, this))
            add(SettingEntry(R.string.settings_interface_avatar_shape, R.string.settings_interface_avatar_shape_supporting, Icons.Outlined.AccountBox, this))
            add(SettingEntry(R.string.settings_interface_show_picture, R.string.settings_interface_show_picture_supporting, Icons.Outlined.AccountCircle, this))
            add(SettingEntry(R.string.settings_interface_colorful_avatars, R.string.settings_interface_colorful_avatars_supporting, Icons.Outlined.Palette, this))
            add(SettingEntry(R.string.settings_interface_gradient_avatars, R.string.settings_interface_gradient_avatars_supporting, Icons.Outlined.Gradient, this))
            add(SettingEntry(R.string.settings_interface_card_roundness, R.string.settings_interface_card_roundness_supporting, Icons.Outlined.RoundedCorner, this))
            add(SettingEntry(R.string.settings_interface_settings_icon_shape, R.string.settings_interface_settings_icon_shape_supporting, Icons.Outlined.Category, this, keywords = listOf(R.string.settings_interface_settings_icon_shape_rounded, R.string.settings_interface_avatar_shape_circle, R.string.settings_interface_avatar_shape_cookie)))
            add(SettingEntry(R.string.settings_interface_transition_animation, R.string.settings_interface_transition_animation_supporting, Icons.Outlined.Animation, this, keywords = listOf(R.string.settings_interface_transition_zoom, R.string.settings_interface_transition_fade)))
            add(SettingEntry(R.string.settings_interface_sheet_position, R.string.settings_interface_sheet_position_supporting, SheetFromTopIcon, this))
            add(SettingEntry(R.string.settings_interface_side_menu, R.string.settings_interface_side_menu_supporting, Icons.Outlined.Menu, this))
            add(SettingEntry(R.string.settings_interface_side_menu_swipe, R.string.settings_interface_side_menu_swipe_supporting, Icons.Outlined.SwipeRight, this))
            add(SettingEntry(R.string.settings_interface_default_bottom_bar, R.string.settings_interface_default_bottom_bar_supporting, Icons.Outlined.SpaceDashboard, this))
            page(SettingsPage.NavigationBar, R.string.settings_bottom_nav_supporting, Icons.Outlined.SwapHoriz)
            add(SettingEntry(R.string.settings_interface_icon_only_bar, R.string.settings_interface_icon_only_bar_supporting, Icons.Outlined.ViewStream, SettingsPage.NavigationBar))
            page(SettingsPage.NavigationStyles, R.string.settings_navigation_styles_summary, Icons.Outlined.DashboardCustomize)
            add(SettingEntry(R.string.settings_top_bar_style, null, Icons.Outlined.VerticalAlignTop, SettingsPage.NavigationStyles,
                keywords = listOf(R.string.settings_bar_style_attached, R.string.settings_top_bar_style_floating, R.string.settings_top_bar_style_minimal)))
            add(SettingEntry(R.string.onboarding_ready_bottom_bar, null, Icons.Outlined.VerticalAlignBottom, SettingsPage.NavigationStyles,
                keywords = listOf(R.string.settings_bar_style_attached, R.string.settings_bottom_nav_style_floating, R.string.content_desc_dialpad, R.string.dialpad_title)))
            add(SettingEntry(R.string.settings_interface_glass_effect, R.string.settings_interface_glass_effect_supporting, Icons.Outlined.BlurOn, this, requires = SettingRequirement.Glass))
            add(SettingEntry(R.string.settings_interface_merge_favorites, R.string.settings_interface_merge_favorites_supporting, Icons.Outlined.Star, this))
        }

        page(SettingsPage.Sound, R.string.settings_sound_vibration_supporting, Icons.AutoMirrored.Outlined.VolumeUp)
        with(SettingsPage.Sound) {
            add(SettingEntry(R.string.settings_sound_dtmf_tone, R.string.settings_sound_dtmf_tone_supporting, Icons.Outlined.Audiotrack, this))
            add(SettingEntry(R.string.settings_sound_dtmf_volume, R.string.settings_sound_dtmf_volume_supporting, Icons.AutoMirrored.Outlined.VolumeUp, this))
            add(SettingEntry(R.string.settings_sound_dialpad_vibration, R.string.settings_sound_dialpad_vibration_supporting, Icons.Outlined.Vibration, this))
            add(SettingEntry(R.string.settings_sound_vibrate_on_answer, R.string.settings_sound_vibrate_on_answer_supporting, Icons.Outlined.Vibration, this))
            add(SettingEntry(R.string.settings_sound_vibrate_on_hangup, R.string.settings_sound_vibrate_on_hangup_supporting, Icons.Outlined.Vibration, this))
            add(SettingEntry(R.string.settings_sound_haptic_scroll, R.string.settings_sound_haptic_scroll_supporting, Icons.Outlined.Gesture, this))
            add(SettingEntry(R.string.settings_sound_vibration_intensity, R.string.settings_sound_vibration_intensity_supporting, Icons.Outlined.Tune, this))
            add(SettingEntry(R.string.settings_sound_missed_call_notifications, R.string.settings_sound_missed_call_notifications_supporting, Icons.AutoMirrored.Outlined.PhoneMissed, this))
            add(SettingEntry(R.string.settings_sound_flip_to_silence, R.string.settings_sound_flip_to_silence_supporting, Icons.Outlined.ScreenRotation, this))
            add(SettingEntry(R.string.settings_sound_ringtone_settings, R.string.settings_sound_ringtone_settings_supporting, Icons.Outlined.MusicNote, this))
        }

        add(SettingEntry(R.string.settings_default_dialer_headline, R.string.settings_default_dialer_supporting, Icons.Outlined.Call, SettingsPage.Main, requires = SettingRequirement.NotDefaultDialer))

        page(SettingsPage.Calls, R.string.settings_call_settings_supporting, Icons.Outlined.SimCard)
        with(SettingsPage.Calls) {
            page(SettingsPage.SpeedDial, R.string.settings_speed_dial_enable_supporting, Icons.Outlined.Speed, R.string.settings_speed_dial_enable)
            add(SettingEntry(R.string.settings_call_default_sim, null, Icons.Outlined.SimCard, this, requires = SettingRequirement.SeveralSimCards))
            add(SettingEntry(R.string.settings_call_calling_accounts, R.string.settings_call_calling_accounts_supporting, Icons.Outlined.Settings, this))
            add(SettingEntry(R.string.settings_sim_show_name, R.string.settings_sim_show_name_supporting, Icons.Outlined.Badge, this, requires = SettingRequirement.SimCards))
            add(SettingEntry(R.string.settings_call_t9_dialing, R.string.settings_call_t9_dialing_supporting, Icons.Outlined.Dialpad, this))
            add(SettingEntry(R.string.settings_call_proximity_sensor, R.string.settings_call_proximity_sensor_supporting, Icons.Outlined.Sensors, this))
            add(SettingEntry(R.string.settings_call_auto_speaker, null, Icons.AutoMirrored.Outlined.VolumeUp, this, keywords = listOf(R.string.settings_call_auto_speaker_once_on, R.string.settings_call_auto_speaker_once_on_supporting, R.string.settings_call_auto_speaker_from_start, R.string.settings_call_auto_speaker_from_start_supporting)))
            add(SettingEntry(R.string.settings_call_incoming_ui, R.string.settings_call_incoming_ui_supporting, Icons.Outlined.PhoneInTalk, this, keywords = listOf(R.string.settings_call_incoming_ui_horizontal_swipe, R.string.settings_call_incoming_ui_buttons, R.string.settings_call_incoming_ui_slide_ios, R.string.settings_call_incoming_ui_vertical_swipe)))
            add(SettingEntry(R.string.settings_call_answer_volume_up, R.string.settings_call_answer_volume_up_supporting, Icons.AutoMirrored.Outlined.VolumeUp, this))
            page(SettingsPage.CallButtons, R.string.settings_call_buttons_supporting, Icons.Outlined.GridView)
            add(SettingEntry(R.string.settings_call_buttons_show_action, R.string.settings_call_buttons_show_action_supporting, Icons.Outlined.TouchApp, SettingsPage.CallButtons))
            add(SettingEntry(R.string.call_bubble_title, R.string.call_bubble_supporting, Icons.Outlined.PictureInPictureAlt, this))
            add(SettingEntry(R.string.settings_call_auto_redial, R.string.settings_call_auto_redial_supporting, Icons.Outlined.Replay, this))
            add(SettingEntry(R.string.settings_call_redial_attempts, R.string.settings_call_redial_attempts_supporting, Icons.Outlined.Refresh, this, shownBy = R.string.settings_call_auto_redial))
            add(SettingEntry(R.string.settings_call_redial_delay, R.string.settings_call_redial_delay_supporting, Icons.Outlined.Timer, this, shownBy = R.string.settings_call_auto_redial))
            add(SettingEntry(R.string.settings_call_waiting, R.string.settings_call_waiting_supporting, Icons.AutoMirrored.Outlined.PhoneCallback, this))
            add(SettingEntry(R.string.settings_call_background_style, null, Icons.Outlined.Gradient, this))
            add(SettingEntry(R.string.settings_call_background_contact_photo, R.string.settings_call_background_contact_photo_supporting, Icons.Outlined.AccountCircle, this, shownBy = R.string.settings_call_background_style))
            add(SettingEntry(R.string.settings_call_default_background, null, Icons.Outlined.Wallpaper, this))
        }

        page(SettingsPage.Recording, R.string.settings_call_recording_entry_supporting, Icons.Outlined.FiberManualRecord)
        with(SettingsPage.Recording) {
            add(SettingEntry(R.string.settings_call_recording_auto, R.string.settings_call_recording_auto_supporting, Icons.Outlined.Autorenew, this, shownBy = R.string.settings_call_recording))
            add(SettingEntry(R.string.settings_call_recording_shizuku, null, Icons.Outlined.Security, this, shownBy = R.string.settings_call_recording))
            add(SettingEntry(R.string.call_recordings_title, R.string.call_recordings_supporting, Icons.Outlined.LibraryMusic, this, shownBy = R.string.settings_call_recording))
            add(SettingEntry(R.string.settings_call_recording_location, null, Icons.Outlined.Folder, this))
            add(SettingEntry(R.string.settings_call_recording_previous, R.string.settings_call_recording_previous_supporting, Icons.Outlined.History, this, shownBy = R.string.settings_call_recording_location))
        }

        page(SettingsPage.Voicemail, R.string.settings_call_voicemail_supporting, Icons.Outlined.Voicemail)
        with(SettingsPage.Voicemail) {
            add(SettingEntry(R.string.settings_voicemail_call_voicemail, R.string.settings_voicemail_call_voicemail_supporting, Icons.Outlined.Voicemail, this))
            add(SettingEntry(R.string.settings_voicemail_ringtone, null, Icons.Outlined.Notifications, this))
            add(SettingEntry(R.string.settings_voicemail_vibration, R.string.settings_voicemail_vibration_supporting, Icons.Outlined.Vibration, this))
            add(SettingEntry(R.string.settings_voicemail_visual_setup, R.string.settings_voicemail_visual_setup_supporting, Icons.Outlined.CloudSync, this, keywords = listOf(R.string.settings_voicemail_visual_header)))
            add(SettingEntry(R.string.voicemail_copy_diagnostics, R.string.voicemail_copy_diagnostics_supporting, Icons.Outlined.ContentCopy, this))
        }

        page(SettingsPage.FakeCall, R.string.fake_call_supporting, Icons.Outlined.TheaterComedy)
        with(SettingsPage.FakeCall) {
            add(SettingEntry(R.string.fake_call_caller, null, Icons.Outlined.Person, this))
            add(SettingEntry(R.string.fake_call_delay, null, Icons.Outlined.Timer, this))
            add(SettingEntry(R.string.fake_call_audio, null, Icons.Outlined.RecordVoiceOver, this))
            add(SettingEntry(R.string.fake_call_repeat, R.string.fake_call_repeat_supporting, Icons.Outlined.Repeat, this, shownBy = R.string.fake_call_audio))
            add(SettingEntry(R.string.fake_call_gesture, R.string.fake_call_gesture_hint, Icons.Outlined.TouchApp, this))
            add(SettingEntry(R.string.fake_call_tile, R.string.fake_call_tile_supporting, Icons.Outlined.DashboardCustomize, this))
            add(SettingEntry(R.string.fake_call_launcher, R.string.fake_call_launcher_supporting, Icons.Outlined.AppShortcut, this))
        }

        page(SettingsPage.Blocked, R.string.settings_blocked_numbers_supporting, Icons.Outlined.Block)
        with(SettingsPage.Blocked) {
            add(SettingEntry(R.string.settings_blocked_log_visibility, R.string.settings_blocked_log_visibility_supporting, Icons.Outlined.Visibility, this))
            add(SettingEntry(R.string.settings_blocked_notifications, R.string.settings_blocked_notifications_supporting, Icons.Outlined.NotificationsPaused, this))
        }

        page(SettingsPage.Backup, R.string.settings_backup_restore_supporting, Icons.Outlined.Backup)
        with(SettingsPage.Backup) {
            add(SettingEntry(R.string.settings_backup_export_contacts, R.string.settings_backup_export_contacts_supporting, Icons.Outlined.FileUpload, this))
            add(SettingEntry(R.string.settings_backup_import_contacts, R.string.settings_backup_import_contacts_supporting, Icons.Outlined.FileDownload, this))
            add(SettingEntry(R.string.settings_backup_export_logs, R.string.settings_backup_export_logs_supporting, Icons.Outlined.History, this))
            add(SettingEntry(R.string.settings_backup_import_logs, R.string.settings_backup_import_logs_supporting, Icons.Outlined.Restore, this))
            add(SettingEntry(R.string.settings_manage_standardize_numbers, R.string.settings_manage_standardize_numbers_supporting, Icons.Outlined.Numbers, this))
        }

        page(SettingsPage.PrivateContacts, R.string.settings_manage_private_contacts_supporting, Icons.Outlined.Lock)
        add(SettingEntry(R.string.private_hidden_calls, R.string.private_hidden_explain, Icons.Outlined.History, SettingsPage.PrivateContacts, keywords = listOf(R.string.private_hidden_title, R.string.action_hide)))
        page(SettingsPage.Visibility, R.string.settings_manage_visibility_supporting, Icons.Outlined.Visibility, R.string.label_local_memory)
        add(SettingEntry(R.string.settings_new_contact_storage, null, Icons.Outlined.PersonAdd, SettingsPage.Main, keywords = listOf(R.string.settings_new_contact_storage_choose, R.string.settings_new_contact_storage_last_used, R.string.contact_edit_private_storage, R.string.label_local_memory)))
        add(SettingEntry(R.string.settings_screenshot_mode, R.string.settings_screenshot_mode_supporting, Icons.Outlined.Screenshot, SettingsPage.Main))
        page(SettingsPage.About, R.string.settings_about_supporting, Icons.Outlined.Info, R.string.about_source_code, R.string.about_check_updates, R.string.about_follow_github)
    }
}
