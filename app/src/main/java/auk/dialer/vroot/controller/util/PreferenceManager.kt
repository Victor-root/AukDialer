package auk.dialer.vroot.controller.util

import android.os.Build
import android.content.Context
import android.content.SharedPreferences
import auk.dialer.vroot.modal.data.IncomingRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferenceManager(context: Context) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs: SharedPreferences = run {
        val deviceContext = context.createDeviceProtectedStorageContext()
        deviceContext.moveSharedPreferencesFrom(context, "auk_prefs")
        deviceContext.getSharedPreferences("auk_prefs", Context.MODE_PRIVATE)
    }

    private val _settingsChanged = MutableStateFlow(0)
    val settingsChanged: StateFlow<Int> = _settingsChanged.asStateFlow()

    // Edge to edge changes how every screen meets the system bars, so the theme follows it as a
    // value of its own, kept in step with whatever writes it (the setting, a restored backup).
    private val _edgeToEdge = MutableStateFlow(getBoolean(KEY_EDGE_TO_EDGE, false))
    val edgeToEdge: StateFlow<Boolean> = _edgeToEdge.asStateFlow()

    // SharedPreferences only keeps a weak reference to its listeners. A listener held in a field
    // nothing reads gets that field stripped by R8, then the listener is garbage collected and
    // settings stop applying until a restart. This singleton is the listener itself instead.
    init {
        prefs.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == KEY_EDGE_TO_EDGE) {
            _edgeToEdge.value = getBoolean(KEY_EDGE_TO_EDGE, false)
        }
        _settingsChanged.value += 1
    }

    /** Every setting ever written, for the journal of a test build to tell those that hold nothing personal. */
    fun all(): Map<String, *> = prefs.all

    /** Tells [listener], to be kept by the caller, of every setting written. */
    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)

    fun getBoolean(key: String, defaultValue: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, defaultValue)
        } catch (e: Exception) {
            defaultValue
        }
    }

    fun setBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    // The header filter toggle needs to react the instant it's tapped, on the same screen that
    // shows the button. Deriving it from settingsChanged (SharedPreferences' own change listener,
    // dispatched on a posted message rather than in step with the click) added a visible lag, so
    // it gets its own StateFlow that updates in the same frame as the tap instead.
    private val _showHeaderFilters = MutableStateFlow(getBoolean(KEY_SHOW_HEADER_FILTERS, false))
    val showHeaderFilters: StateFlow<Boolean> = _showHeaderFilters.asStateFlow()

    fun setShowHeaderFilters(value: Boolean) {
        setBoolean(KEY_SHOW_HEADER_FILTERS, value)
        _showHeaderFilters.value = value
    }

    /** Whether the headers slide away as a list scrolls: with edge to edge on, until it is chosen apart. */
    fun hidesHeaderOnScroll(): Boolean =
        getBoolean(KEY_HIDE_HEADER_ON_SCROLL, getBoolean(KEY_EDGE_TO_EDGE, false))

    /**
     * How much of the accent the headers and the bars take, from none to [BAR_ACCENT_MAX]. Until it is
     * chosen: all of it, none on glass.
     */
    fun barAccent(): Int {
        val default = when {
            getBoolean(KEY_PLAIN_BARS, false) -> 0
            hasGlassEffect() -> 0
            else -> BAR_ACCENT_MAX
        }
        return getInt(KEY_BAR_ACCENT, default).coerceIn(0, BAR_ACCENT_MAX)
    }

    fun hasGlassEffect(): Boolean = isGlassPossible && getBoolean(KEY_GLASS_EFFECT, false)

    /**
     * Turns the glass effect on with neutral bars, which the colour can then be raised from, and off
     * with the bars' colour back to what it was before.
     */
    fun setGlassEffect(enabled: Boolean) {
        val editor = prefs.edit().putBoolean(KEY_GLASS_EFFECT, enabled)
        if (enabled) {
            editor.putInt(KEY_BAR_ACCENT_BEFORE_GLASS, barAccent()).putInt(KEY_BAR_ACCENT, 0)
        } else if (prefs.contains(KEY_BAR_ACCENT_BEFORE_GLASS)) {
            editor.putInt(KEY_BAR_ACCENT, getInt(KEY_BAR_ACCENT_BEFORE_GLASS, BAR_ACCENT_MAX))
                .remove(KEY_BAR_ACCENT_BEFORE_GLASS)
        }
        editor.apply()
    }

    fun getString(key: String, defaultValue: String?): String? {
        return try {
            prefs.getString(key, defaultValue)
        } catch (e: Exception) {
            defaultValue
        }
    }

    fun setString(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }

    fun getInt(key: String, defaultValue: Int): Int {
        return try {
            prefs.getInt(key, defaultValue)
        } catch (e: Exception) {
            defaultValue
        }
    }

    fun setInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    /** What calls do with the speaker by themselves: one of the AUTO_SPEAKER values. */
    var autoSpeaker: Int
        get() = when {
            getBoolean(KEY_SPEAKER_AT_START_ONLY, false) -> AUTO_SPEAKER_AT_START_ONLY
            !getBoolean(KEY_PROXIMITY_SPEAKER_SWITCH, false) -> AUTO_SPEAKER_OFF
            getBoolean(KEY_PROXIMITY_SPEAKER_FIRST, false) -> AUTO_SPEAKER_FROM_START
            else -> AUTO_SPEAKER_ONCE_ON
        }
        set(value) {
            setBoolean(KEY_SPEAKER_AT_START_ONLY, value == AUTO_SPEAKER_AT_START_ONLY)
            setBoolean(KEY_PROXIMITY_SPEAKER_SWITCH, value == AUTO_SPEAKER_ONCE_ON || value == AUTO_SPEAKER_FROM_START)
            setBoolean(KEY_PROXIMITY_SPEAKER_FIRST, value == AUTO_SPEAKER_FROM_START)
        }

    fun setLastUsedNumber(contactId: String, number: String) {
        prefs.edit().putString("last_used_number_$contactId", number).apply()
    }

    fun getLastUsedNumber(contactId: String): String? {
        return prefs.getString("last_used_number_$contactId", null)
    }

    fun setFavoriteNumber(contactId: String, number: String?) {
        prefs.edit().putString("favorite_number_$contactId", number).apply()
    }

    fun getFavoriteNumber(contactId: String): String? {
        return prefs.getString("favorite_number_$contactId", null)
    }

    /** The SIM, by its phone account's id, a contact is always called with. Null for the default one. */
    fun setContactSim(contactId: String, accountId: String?) {
        prefs.edit().putString(CONTACT_SIM_PREFIX + contactId, accountId).apply()
    }

    fun getContactSim(contactId: String): String? {
        return prefs.getString(CONTACT_SIM_PREFIX + contactId, null)
    }

    fun hasContactSims(): Boolean = prefs.all.keys.any { it.startsWith(CONTACT_SIM_PREFIX) }

    /** What becomes of a contact's calls. Null where nothing was chosen here. */
    fun setIncomingRule(contactId: String, rule: IncomingRule?) {
        prefs.edit().putString(CONTACT_INCOMING_PREFIX + contactId, rule?.name).apply()
    }

    fun getIncomingRule(contactId: String): IncomingRule? =
        prefs.getString(CONTACT_INCOMING_PREFIX + contactId, null)?.let { name -> IncomingRule.entries.find { it.name == name } }

    fun hasIncomingRules(): Boolean = prefs.all.keys.any { it.startsWith(CONTACT_INCOMING_PREFIX) }

    fun setFavoriteEmail(contactId: String, email: String?) {
        prefs.edit().putString("favorite_email_$contactId", email).apply()
    }

    fun getFavoriteEmail(contactId: String): String? {
        return prefs.getString("favorite_email_$contactId", null)
    }

    fun getFavoritesOrder(): List<String> {
        val orderStr = getString(KEY_FAVORITES_ORDER, null) ?: return emptyList()
        return orderStr.split(",").filter { it.isNotEmpty() }
    }

    fun setFavoritesOrder(order: List<String>) {
        setString(KEY_FAVORITES_ORDER, order.joinToString(","))
    }

    fun topBarStyle(): Int = when (getInt(KEY_TOP_BAR_STYLE, TOP_BAR_ATTACHED)) {
        TOP_BAR_FLOATING -> TOP_BAR_FLOATING
        TOP_BAR_MINIMAL -> TOP_BAR_MINIMAL
        else -> TOP_BAR_ATTACHED
    }

    fun floatingBottomNav(): Boolean = getBoolean(KEY_FLOATING_BOTTOM_NAV, false)

    fun getBottomNavOrder(): List<Int> {
        val stored = getString(KEY_BOTTOM_NAV_ORDER, null)
        val parsed = stored
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { DEFAULT_BOTTOM_NAV_ORDER.contains(it) }
            ?.distinct()
            ?: emptyList()

        val result = parsed.toMutableList()
        if (result.isEmpty() && getBoolean(KEY_FLIP_BOTTOM_NAV, false)) {
            result.addAll(DEFAULT_BOTTOM_NAV_ORDER.reversed())
        }
        DEFAULT_BOTTOM_NAV_ORDER.forEach { tab ->
            if (!result.contains(tab)) result.add(tab)
        }
        return result
    }

    fun setBottomNavOrder(order: List<Int>) {
        setString(KEY_BOTTOM_NAV_ORDER, order.joinToString(","))
    }

    fun getHiddenBottomNavTabs(): Set<Int> {
        val stored = getString(KEY_BOTTOM_NAV_HIDDEN, null) ?: return emptySet()
        return stored.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    fun setHiddenBottomNavTabs(hidden: Set<Int>) {
        setString(KEY_BOTTOM_NAV_HIDDEN, hidden.joinToString(","))
    }

    fun getVisibleBottomNavTabs(): List<Int> {
        val hidden = getHiddenBottomNavTabs()
        val visible = getBottomNavOrder().filter { !hidden.contains(it) }
        return visible.ifEmpty { listOf(TAB_RECENTS) }
    }

    fun resetBottomNavLayout() {
        setBottomNavOrder(DEFAULT_BOTTOM_NAV_ORDER)
        setHiddenBottomNavTabs(emptySet())
        setBoolean(KEY_FLIP_BOTTOM_NAV, false)
    }

    fun contactBackgroundIdKey(contactId: String): String {
        return CONTACT_BACKGROUND_PREFIX + contactId
    }

    fun contactBackgroundNumberKey(numberKey: String): String {
        return CONTACT_BACKGROUND_NUMBER_PREFIX + numberKey
    }

    fun setContactBackground(contactId: String, uri: String?) {
        if (uri == null) {
            prefs.edit().remove(contactBackgroundIdKey(contactId)).apply()
        } else {
            prefs.edit().putString(contactBackgroundIdKey(contactId), uri).apply()
        }
    }

    fun getContactBackground(contactId: String): String? {
        return try {
            prefs.getString(contactBackgroundIdKey(contactId), null)
        } catch (e: Exception) {
            null
        }
    }

    fun setContactBackgroundForNumber(numberKey: String, value: String?) {
        if (value == null) {
            prefs.edit().remove(contactBackgroundNumberKey(numberKey)).apply()
        } else {
            prefs.edit().putString(contactBackgroundNumberKey(numberKey), value).apply()
        }
    }

    fun getContactBackgroundForNumber(numberKey: String): String? {
        return try {
            prefs.getString(contactBackgroundNumberKey(numberKey), null)
        } catch (e: Exception) {
            null
        }
    }

    fun getContactBackgroundEntries(): Map<String, String> {
        return try {
            prefs.all
                .filterKeys { it.startsWith(CONTACT_BACKGROUND_PREFIX) }
                .mapNotNull { entry ->
                    val value = entry.value as? String
                    if (value.isNullOrBlank()) null else entry.key to value
                }
                .toMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun getContactBackgroundNumberEntries(): Map<String, String> {
        return getContactBackgroundEntries()
            .filterKeys { it.startsWith(CONTACT_BACKGROUND_NUMBER_PREFIX) }
            .mapKeys { it.key.removePrefix(CONTACT_BACKGROUND_NUMBER_PREFIX) }
    }

    fun updateContactBackgroundEntries(updates: Map<String, String?>) {
        if (updates.isEmpty()) return
        val editor = prefs.edit()
        var touched = false
        updates.forEach { (key, value) ->
            if (key.startsWith(CONTACT_BACKGROUND_PREFIX)) {
                touched = true
                if (value == null) editor.remove(key) else editor.putString(key, value)
            }
        }
        if (touched) editor.apply()
    }

    fun getVisibleAccounts(): Set<String>? {
        val str = getString(KEY_VISIBLE_ACCOUNTS, null) ?: return null
        return str.split(",").filter { it.isNotEmpty() }.toSet()
    }

    fun setVisibleAccounts(accounts: Set<String>) {
        setString(KEY_VISIBLE_ACCOUNTS, accounts.joinToString(","))
    }

    companion object {
        const val CONTACT_BACKGROUND_PREFIX = "contact_background_"
        const val CONTACT_BACKGROUND_NUMBER_PREFIX = "contact_background_num_"

        const val KEY_DYNAMIC_COLORS = "dynamic_colors"
        const val DEFAULT_DYNAMIC_COLORS = false
        const val KEY_AMOLED_MODE = "amoled_mode"
        const val KEY_VIVID_COLORS = "vivid_colors"
        const val KEY_EDGE_TO_EDGE = "edge_to_edge"
        const val KEY_HIDE_HEADER_ON_SCROLL = "hide_header_on_scroll"
        const val KEY_SCREENSHOT_MODE = "screenshot_mode"
        // The switch before KEY_BAR_ACCENT: still read for who had set it.
        const val KEY_PLAIN_BARS = "plain_bars"
        const val KEY_BAR_ACCENT = "bar_accent"
        const val BAR_ACCENT_MAX = 10
        private const val KEY_BAR_ACCENT_BEFORE_GLASS = "bar_accent_before_glass"
        const val KEY_SIDE_MENU = "side_menu"
        const val KEY_SIDE_MENU_SWIPE = "side_menu_swipe"
        const val KEY_SHOW_FIRST_LETTER = "show_first_letter"
        const val KEY_COLORFUL_AVATARS = "colorful_avatars"
        const val KEY_GRADIENT_AVATARS = "gradient_avatars"
        const val KEY_SHOW_PICTURE = "show_picture"
        const val KEY_TOP_BAR_STYLE = "top_bar_style"
        const val TOP_BAR_ATTACHED = 0
        const val TOP_BAR_FLOATING = 1
        const val TOP_BAR_MINIMAL = 2
        const val KEY_FLOATING_BOTTOM_NAV = "floating_bottom_nav"

        const val KEY_ICON_ONLY_NAV = "icon_only_nav"
        const val KEY_GLASS_EFFECT = "glass_effect"

        /** Android blurs what is behind an element from 12 on only. */
        val isGlassPossible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        const val KEY_FLIP_BOTTOM_NAV = "flip_bottom_nav"
        const val KEY_DEFAULT_BOTTOM_NAV = "default_bottom_nav"
        const val KEY_DTMF_TONE = "dtmf_tone"
        const val KEY_DIALPAD_VIBRATION = "dialpad_vibration"
        const val KEY_SPEED_DIAL = "speed_dial"
        const val KEY_T9_DIALING = "t9_dialing"
        const val KEY_PROXIMITY_SENSOR = "proximity_sensor"
        const val KEY_PROXIMITY_SPEAKER_SWITCH = "proximity_speaker_switch"
        const val KEY_PROXIMITY_SPEAKER_FIRST = "proximity_speaker_first"
        const val KEY_SPEAKER_AT_START_ONLY = "speaker_at_start_only"
        const val AUTO_SPEAKER_OFF = 0
        const val AUTO_SPEAKER_ONCE_ON = 1
        const val AUTO_SPEAKER_FROM_START = 2
        const val AUTO_SPEAKER_AT_START_ONLY = 3
        const val KEY_INCOMING_CALL_POPUP = "incoming_call_popup"
        const val KEY_AUTO_REDIAL_BUSY = "auto_redial_busy"
        const val KEY_REDIAL_ATTEMPTS = "redial_attempts"
        const val KEY_REDIAL_DELAY = "redial_delay"
        const val KEY_BLOCK_LOG_VISIBILITY = "block_log_visibility"
        const val KEY_BLOCK_NOTIFICATION = "block_notification"
        const val KEY_VIBRATE_ON_ANSWER = "vibrate_on_answer"
        const val KEY_VIBRATE_ON_HANGUP = "vibrate_on_hangup"
        const val KEY_ROUND_AVATARS = "round_avatars"
        const val KEY_SHOW_DIVIDERS = "show_dividers"
        const val KEY_SHOW_HEADER_FILTERS = "show_header_filters"
        const val KEY_TRANSITION_STYLE = "transition_animation_style"
        const val KEY_SORT_SHEET_POSITION = "sort_sheet_position"
        const val SHEET_POSITION_TOP = 0
        const val SHEET_POSITION_BOTTOM = 1
        const val KEY_DIALPAD_STYLE = "dialpad_style"
        const val KEY_VOICEMAIL_NUMBER = "voicemail_number"
        const val KEY_VOICEMAIL_VIBRATION = "voicemail_vibration"
        const val KEY_VOICEMAIL_RINGTONE = "voicemail_ringtone"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_AUTO_ANSWER_DELAY = "auto_answer_delay"
        const val KEY_SHOW_CALL_SUMMARY_TOAST = "show_call_summary_toast"
        const val KEY_VIBRATE_OUTGOING_RINGING = "vibrate_outgoing_ringing"
        const val KEY_FLIP_TO_SILENCE = "flip_to_silence"
        /** Calls with hidden contacts: 0 in the call log under their number alone, 1 kept out of it. */
        const val KEY_HIDDEN_CONTACT_CALLS = "hidden_contact_calls"
        const val KEY_CALL_BUBBLE = "call_bubble"
        /** Where the bubble was left: on which side, and how far down in thousandths. */
        const val KEY_CALL_BUBBLE_LEFT = "call_bubble_left"
        const val KEY_CALL_BUBBLE_DOWN = "call_bubble_down"
        const val KEY_FAKE_CALL_NAME = "fake_call_name"
        const val KEY_FAKE_CALL_NUMBER = "fake_call_number"
        const val KEY_FAKE_CALL_DELAY = "fake_call_delay"
        const val KEY_FAKE_CALL_AUDIO_NAME = "fake_call_audio_name"
        const val KEY_FAKE_CALL_REPEAT = "fake_call_repeat"
        const val KEY_FAKE_CALL_GESTURE = "fake_call_gesture"
        const val KEY_FAKE_CALL_AT = "fake_call_at"
        const val KEY_SILENCE_UNKNOWN = "silence_unknown_calls"
        const val KEY_DISPLAY_CARRIER_INFO = "display_carrier_info"
        const val KEY_CALL_DURATION_DISPLAY = "call_duration_display_mode"
        const val KEY_CALL_LOG_GROUPING = "call_log_grouping"
        const val KEY_DIALPAD_LAYOUT = "dialpad_layout_style"
        const val KEY_AVATAR_SHAPE = "avatar_shape"
        const val KEY_SETTINGS_ICON_COLORS = "settings_icon_colors"
        const val SETTINGS_ICON_COLORS_THEME = 0
        const val SETTINGS_ICON_COLORS_SECTION = 1
        const val KEY_SETTINGS_ICON_SHAPE = "settings_icon_shape"
        const val SETTINGS_ICON_SHAPE_ROUNDED = 0
        // The seed of a colour from the app's palette, or 0 for the theme's own.
        const val KEY_CALL_BUTTON_COLOR = "call_button_color"
        const val KEY_SWIPE_TO_CALL = "swipe_to_call"
        const val KEY_DIALPAD_VIBRATION_STRENGTH = "dialpad_vibration_strength"
        const val KEY_DTMF_TONE_VOLUME = "dtmf_tone_volume"
        const val KEY_HAPTIC_LIST_SCROLL = "haptic_list_scroll"
        const val KEY_VIBRATION_INTENSITY_DIALPAD = "vibration_intensity_dialpad"
        const val KEY_VIBRATION_INTENSITY_ANSWER = "vibration_intensity_answer"
        const val KEY_VIBRATION_INTENSITY_HANGUP = "vibration_intensity_hangup"
        const val KEY_VIBRATION_INTENSITY_SCROLL = "vibration_intensity_scroll"
        const val KEY_MISSED_CALL_NOTIFICATIONS = "missed_call_notifications"
        const val KEY_SEARCH_MATCH_MODE = "search_match_mode"
        const val KEY_QUICK_RESPONSE_ENABLED = "quick_response_enabled"
        const val KEY_INCOMING_CALL_UI_MODE = "incoming_call_ui_mode"
        // Whether a SIM's badge on calls and voicemail has its name beside it.
        const val KEY_SIM_SHOW_NAME = "sim_show_name"
        private const val SIM_NAME_PREFIX = "sim_name_"

        /** Where the name the user gives the SIM kept under [simKey] is stored. */
        fun simNameKey(simKey: String) = SIM_NAME_PREFIX + simKey

        /** Where the colour the user gives that SIM is stored, absent for the one set in Android. */
        fun simColorKey(simKey: String) = "sim_color_$simKey"

        /** Whether volume up answers a ringing call. */
        const val KEY_ANSWER_WITH_VOLUME_UP = "answer_with_volume_up"
        const val KEY_CALL_BACKGROUND_STYLE = "call_background_style"

        /** Whether [CALL_BACKGROUND_ANIMATED] shows the contact's photo, blurred, behind its circles. */
        const val KEY_CALL_BACKGROUND_CONTACT_PHOTO = "call_background_contact_photo"

        // What the call screen shows behind it when no image is set for the call.
        const val CALL_BACKGROUND_ANIMATED = 0
        const val CALL_BACKGROUND_PLAIN = 1
        const val CALL_BACKGROUND_GRADIENT = 2
        const val CALL_BACKGROUND_PHOTO = 3
        const val CALL_BACKGROUND_WAVES = 4
        const val CALL_BACKGROUND_RINGS = 5
        const val CALL_BACKGROUND_BUBBLES = 6
        const val CALL_BACKGROUND_AURORA = 7
        const val KEY_SHOW_CARDS = "show_cards"
        const val KEY_SHOW_CALL_SCREEN_AVATAR = "show_call_screen_avatar"
        const val KEY_CARD_ROUNDNESS = "card_roundness"
        const val KEY_ONBOARDING_SHOWN = "onboarding_shown"
        const val CONTACT_SIM_PREFIX = "favorite_sim_"
        const val CONTACT_INCOMING_PREFIX = "contact_incoming_"
        const val KEY_LAST_USED_ACCOUNT_NAME = "last_used_account_name"
        const val KEY_LAST_USED_ACCOUNT_TYPE = "last_used_account_type"

        /** Where new contacts go, one of [ContactStorage]: unset, where the last one was saved. */
        const val KEY_NEW_CONTACT_STORAGE = "new_contact_storage"
        const val KEY_FAVORITES_ORDER = "favorites_order"
        const val KEY_VISIBLE_ACCOUNTS = "visible_accounts"
        const val KEY_CONTACT_SORT_ORDER = "contact_sort_order"
        const val KEY_CONTACT_DISPLAY_ORDER = "contact_display_order"
        const val KEY_CALL_LOG_SORT_ORDER = "call_log_sort_order"
        const val KEY_VOICEMAIL_SORT_ORDER = "voicemail_sort_order"
        const val KEY_RECORDINGS_SORT_ORDER = "recordings_sort_order"
        const val KEY_FAVORITES_SORT_ORDER = "favorites_sort_order"
        const val KEY_FAVORITES_LAYOUT = "favorites_layout"
        const val KEY_CALL_RECORDING = "call_recording"
        const val KEY_CALL_RECORDING_AUTO = "call_recording_auto"
        const val KEY_RECORDING_LOCATION = "recording_location"
        const val KEY_RECORDING_FOLDER = "recording_folder"
        const val KEY_BOTTOM_NAV_ORDER = "bottom_nav_order"
        const val KEY_BOTTOM_NAV_HIDDEN = "bottom_nav_hidden"
        const val KEY_MERGE_FAVORITES_RECENTS = "merge_favorites_recents"
        const val KEY_RECENTS_FAVORITES_COLLAPSED = "recents_favorites_collapsed"
        const val KEY_APP_ICON_COLOR = "app_icon_color"
        const val KEY_APPLY_COLOR_TO_ICON = "apply_color_to_icon"
        const val KEY_DEBUG_CALL_NUMBER = "debug_call_number"
        const val KEY_DEBUG_CALL_PRESENTATION = "debug_call_presentation"
        const val KEY_DEBUG_CALL_SIM = "debug_call_sim"
        const val KEY_DEBUG_CALL_FORWARDING = "debug_call_forwarding"
        const val KEY_DEBUG_CALL_FORWARDED_FROM = "debug_call_forwarded_from"
        const val KEY_DEBUG_CALL_DELAY = "debug_call_delay"
        const val KEY_DEBUG_CALL_HANG_UP = "debug_call_hang_up"
        const val KEY_DEBUG_CALL_SECOND_AFTER = "debug_call_second_after"
        const val KEY_DEBUG_CALL_SECOND_NUMBER = "debug_call_second_number"

        const val TAB_RECENTS = 0
        const val TAB_FAVORITES = 1
        const val TAB_CONTACTS = 2
        const val TAB_VOICEMAIL = 3
        const val TAB_RECORDINGS = 4

        val DEFAULT_BOTTOM_NAV_ORDER = listOf(TAB_RECENTS, TAB_CONTACTS, TAB_FAVORITES, TAB_VOICEMAIL, TAB_RECORDINGS)
    }
}
