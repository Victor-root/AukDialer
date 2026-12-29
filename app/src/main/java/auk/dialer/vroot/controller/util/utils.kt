package auk.dialer.vroot.controller.util
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Telephony
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.text.format.DateUtils
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.data.Contact
import java.text.Collator
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun isYesterday(timestamp: Long): Boolean {
    return DateUtils.isToday(timestamp + DateUtils.DAY_IN_MILLIS)
}

private fun isSameYear(timestamp1: Long, timestamp2: Long): Boolean {
    val cal1 = Calendar.getInstance().apply { timeInMillis = timestamp1 }
    val cal2 = Calendar.getInstance().apply { timeInMillis = timestamp2 }
    return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR)
}

private fun getRelativeDay(context: Context, timestamp: Long): String? {
    return when {
        DateUtils.isToday(timestamp) -> context.getString(R.string.date_today)
        isYesterday(timestamp) -> context.getString(R.string.date_yesterday)
        else -> null
    }
}

// Deriving the best pattern for a locale and building a SimpleDateFormat from it are both
// non-trivial: a call log grouped by day was calling formatDateHeader per entry, redoing this for
// every single call instead of once per distinct pattern, which is what actually made grouping a
// few thousand entries slow. Only the skeleton and locale affect the result, and there are only
// ever two skeletons, so a small per-thread cache turns that into at most two lookups.
private val dateHeaderFormatCache = ThreadLocal.withInitial { mutableMapOf<Pair<Locale, String>, SimpleDateFormat>() }

private fun dateHeaderFormat(locale: Locale, skeleton: String): SimpleDateFormat {
    return dateHeaderFormatCache.get()!!.getOrPut(locale to skeleton) {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
        SimpleDateFormat(pattern, locale)
    }
}

// The same for every call: getTimeFormat works its pattern out again each time, from the locale's
// pattern generator, which cost more than anything else in a call log row. Kept per thread, as a
// SimpleDateFormat is not safe to share, and per 12/24 hour setting and time zone, which a format
// keeps from when it was made while the user can change them.
private data class TimeFormatKey(val locale: Locale, val is24Hour: Boolean, val timeZone: String)

private val timeFormatCache = ThreadLocal.withInitial { mutableMapOf<TimeFormatKey, java.text.DateFormat>() }

private fun timeFormat(context: Context): java.text.DateFormat {
    val key = TimeFormatKey(
        Locale.getDefault(),
        android.text.format.DateFormat.is24HourFormat(context),
        java.util.TimeZone.getDefault().id
    )
    return timeFormatCache.get()!!.getOrPut(key) { android.text.format.DateFormat.getTimeFormat(context) }
}

fun formatDateHeader(context: Context, timestamp: Long): String {
    val relative = getRelativeDay(context, timestamp)
    if (relative != null) return relative

    // A fixed "MMMM d" pattern always reads month-first, which is only how English orders it -
    // French puts the day first ("3 septembre", not "septembre 3"). getBestDateTimePattern asks
    // the locale for the right order instead of assuming one.
    val locale = Locale.getDefault()
    val skeleton = if (isSameYear(timestamp, System.currentTimeMillis())) "MMMMd" else "yMMMMd"
    return dateHeaderFormat(locale, skeleton).format(Date(timestamp))
}

/**
 * The items under a header per day, in their order: the day is worked out by arithmetic, and only
 * its first item formatted, rather than formatting every item's date to compare the texts, which
 * on a call log of a few thousand entries held up the frame that showed it.
 */
inline fun <T> List<T>.groupedByDay(context: Context, crossinline dateOf: (T) -> Long): Map<String, List<T>> {
    val zone = java.util.TimeZone.getDefault()
    val days = LinkedHashMap<Long, MutableList<T>>()
    for (item in this) {
        val date = dateOf(item)
        days.getOrPut(Math.floorDiv(date + zone.getOffset(date), DateUtils.DAY_IN_MILLIS)) { mutableListOf() } += item
    }
    val grouped = LinkedHashMap<String, MutableList<T>>()
    for (items in days.values) {
        grouped.getOrPut(formatDateHeader(context, dateOf(items.first()))) { mutableListOf() } += items
    }
    return grouped
}

fun formatDate(context: Context, timestamp: Long): String {
    val relative = getRelativeDay(context, timestamp)
    val time = timeFormat(context).format(Date(timestamp))

    return if (relative != null) "$relative, $time" else "${formatDateHeader(context, timestamp)}, $time"
}

fun formatTime(context: Context, timestamp: Long): String = timeFormat(context).format(Date(timestamp))

fun formatDuration(durationSeconds: Long): String {
    return DateUtils.formatElapsedTime(durationSeconds)
}

/**
 * The call log stores each number exactly as it was dialled or reported by the network, so the
 * same French line can turn up as "+33476289070" one call and "0476289070" the next, depending on
 * nothing more than which way it happened to arrive that time. formatNumber only adds spacing, it
 * never reconciles the two, so the raw +33 form is folded back to the familiar 0-prefixed one first.
 * A genuinely foreign number has no +33 to fold and keeps its own country code, as it should.
 */
fun formatPhoneNumber(number: String): String {
    val country = Locale.getDefault().country
    val key = "$country|$number"
    formattedNumbers.get(key)?.let { return it }
    val formatted = PhoneNumberUtils.formatNumber(toNationalFrenchNumber(number), country) ?: number
    formattedNumbers.put(key, formatted)
    return formatted
}

/** A formatted number that goes whole to the next line when it does not fit on this one. */
fun String.unbroken(): String = replace(' ', '\u00A0')

// Every call log, contact and voicemail row formats its number, and the same few numbers come back
// over and over: formatNumber parses each one in full, and logs it, every time.
private val formattedNumbers = android.util.LruCache<String, String>(512)

/** [number] without what only makes it easier to read. A "(0)" says digits to leave out: only a French number's is known to go. */
fun withoutSeparators(number: String): String {
    val french = toNationalFrenchNumber(number)
    return when {
        "(0)" !in number -> strip(number)
        french != number -> "+33" + french.drop(1)
        else -> number
    }
}

private fun strip(number: String): String = number.filterNot { it.isWhitespace() || it in "()-./" }

internal fun toNationalFrenchNumber(number: String): String {
    val stripped = strip(number)
    val prefix = listOf("+33", "0033").firstOrNull(stripped::startsWith) ?: return number
    // Some are written "+33 (0)6 12...", with both.
    return "0" + stripped.removePrefix(prefix).removePrefix("0")
}

private val DIACRITICS = "\\p{Mn}+".toRegex()

/** The text without its accents, so "Hélène" is found by "helene" and maps to the right keys. */
fun String.withoutAccents(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(DIACRITICS, "")

/** The letter a name is filed under in the contact list: its first letter without accent, or '#'. */
fun indexLetter(name: String): Char {
    val first = name.withoutAccents().firstOrNull()?.uppercaseChar() ?: return '#'
    return if (first.isLetter()) first else '#'
}

/**
 * The items under a header per initial, in name order. An item with no [nameOf] goes by its
 * [fallbackOf] under '#', after the others. [byLastName] files them by the last word of the name,
 * as the contact list does for a contact with no separate last name.
 */
fun <T> List<T>.groupedByInitial(
    byLastName: Boolean,
    nameOf: (T) -> String?,
    fallbackOf: (T) -> String
): Map<String, List<T>> {
    fun keyOf(item: T): String = nameOf(item)?.let { if (byLastName) it.substringAfterLast(' ') else it } ?: fallbackOf(item)
    val collator = nameCollator()
    val sorted = sortedWith(compareBy<T> { nameOf(it) == null }.thenBy(collator) { keyOf(it) })
    val grouped = LinkedHashMap<String, MutableList<T>>()
    for (item in sorted) {
        val initial = if (nameOf(item) == null) '#' else indexLetter(keyOf(item))
        grouped.getOrPut(initial.toString()) { mutableListOf() } += item
    }
    val others = grouped.remove("#")
    if (others != null) grouped["#"] = others
    return grouped
}

/** The calls under a header per initial; a caller with no name goes by number. */
fun List<CallLogEntry>.groupedByInitial(byLastName: Boolean): Map<String, List<CallLogEntry>> =
    groupedByInitial(byLastName, { call -> call.name?.trim()?.takeIf { it.isNotEmpty() && it != call.number } }, { it.number })

/** Orders names the way the user's language does, accented letters with their base letter. */
fun nameCollator(): Collator = Collator.getInstance(Locale.getDefault())

/**
 * Whether [query] finds this contact: its name, nickname or company without minding accents or case,
 * or one of its numbers whatever the spacing and the +33 or 0 form.
 */
fun Contact.matchesSearch(query: String): Boolean = SearchableContact(this).matches(query)

/** The line shown under a contact's name in lists: its company, or else its nickname. */
val Contact.subtitle: String?
    get() = company?.takeIf { it.isNotBlank() } ?: nickname?.takeIf { it.isNotBlank() }

fun normalizePhoneNumber(number: String): String {
    return PhoneNumberUtils.normalizeNumber(number)
}

/**
 * The key both forms of one number share, +33 and 0 for a French line, to match a call to its
 * contact. Without folding them first, "+33612345678" and "0612345678" never met.
 */
fun phoneLookupKey(number: String): String {
    val normalized = normalizePhoneNumber(toNationalFrenchNumber(number))
    return if (normalized.length >= 10) normalized.takeLast(10) else normalized
}

/**
 * Loose comparison, on purpose: it matches on the trailing digits, so the same
 * line stored as 0612345678 and received as +33612345678 counts as one number.
 * Its replacement, areSamePhoneNumber, needs a country code, is stricter about
 * formats it does not recognise, and only exists from API 33.
 */
@Suppress("DEPRECATION")
fun areNumbersEqual(num1: String?, num2: String?): Boolean {
    if (num1 == null || num2 == null) return false
    return PhoneNumberUtils.compare(num1, num2)
}

/**
 * The last four digits of [number], which two numbers [areNumbersEqual] matches always share, or ""
 * when it has fewer: a key to narrow a search to a few candidates, each still checked with
 * [areNumbersEqual]. Digits after a pause or wait are the extension, which the comparison ignores.
 */
fun numberMatchKey(number: String): String {
    val end = number.indexOfAny(charArrayOf(',', ';')).let { if (it < 0) number.length else it }
    val key = StringBuilder(4)
    var i = end - 1
    while (i >= 0 && key.length < 4) {
        if (number[i].isDigit()) key.append(number[i])
        i--
    }
    return if (key.length == 4) key.reverse().toString() else ""
}

/** The number chosen as [contact]'s default, as long as the contact still has it. */
fun PreferenceManager.favoriteNumberOf(contact: Contact): String? =
    getFavoriteNumber(contact.id)?.takeIf { favorite -> contact.phoneNumbers.any { areNumbersEqual(it, favorite) } }

fun deduplicateNumbers(numbers: List<String>): List<String> {
    val unique = mutableListOf<String>()
    numbers.forEach { number ->
        val existingIndex = unique.indexOfFirst { areNumbersEqual(it, number) }
        if (existingIndex == -1) {
            unique.add(number)
        } else {
            val existing = unique[existingIndex]
            if (number.contains("+") && !existing.contains("+")) {
                unique[existingIndex] = number
            } else if (number.length > existing.length && (number.contains("+") == existing.contains("+"))) {
                unique[existingIndex] = number
            }
        }
    }
    return unique
}

fun isAirplaneModeOn(context: Context): Boolean {
    return try {
        android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    } catch (e: Exception) {
        Journal.failed(e) { "phone" }
        false
    }
}

fun isVoicemailNumber(context: Context, number: String?): Boolean {
    if (number.isNullOrBlank()) return false
    val clean = number.trim()
    if (clean.equals("voicemail", ignoreCase = true) || clean.startsWith("voicemail:", ignoreCase = true)) {
        return true
    }
    val prefs = PreferenceManager(context)
    val configuredVm = prefs.getString(PreferenceManager.KEY_VOICEMAIL_NUMBER, null)
    if (!configuredVm.isNullOrBlank() && areNumbersEqual(clean, configuredVm)) {
        return true
    }
    val sysVm = getSystemVoicemailNumber(context)
    if (!sysVm.isNullOrBlank() && areNumbersEqual(clean, sysVm)) {
        return true
    }
    return try {
        @Suppress("DEPRECATION")
        PhoneNumberUtils.isVoiceMailNumber(clean)
    } catch (e: Exception) {
        Journal.failed(e) { "phone" }
        false
    }
}

fun getSystemVoicemailNumber(context: Context): String? {
    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
    if (checkPhonePermission(context)) {
        try {
            val accounts = telecomManager.callCapablePhoneAccounts
            val defaultHandle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                telecomManager.getDefaultOutgoingPhoneAccount(Uri.fromParts("tel", "123", null).scheme)
            } else null
            
            val handle = defaultHandle ?: accounts.firstOrNull()
            if (handle != null) {
                val num = telecomManager.getVoiceMailNumber(handle)
                if (!num.isNullOrEmpty()) return num
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "phone" }
        } catch (e: Exception) {
            Journal.failed(e) { "phone" }
        }
        
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val num = tm.voiceMailNumber
            if (!num.isNullOrEmpty()) return num
        } catch (e: SecurityException) {
            Journal.failed(e) { "phone" }
        } catch (e: Exception) {
            Journal.failed(e) { "phone" }
        }
    }
    return null
}

// Not refused in airplane mode: Wi-Fi calling still works there, and the system turns the radio back
// on for an emergency number. A call that then fails says why once it ends.
fun makeCall(context: Context, writtenNumber: String, accountHandle: PhoneAccountHandle? = null, contactId: String? = null) {
    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
    // Telecom would dial the zero of "+33 (0)6...", which is not to be.
    val number = if ("(0)" in writtenNumber) withoutSeparators(writtenNumber) else writtenNumber

    val uri = if (number.startsWith("voicemail:")) {
        Uri.parse(number)
    } else if (number.contains("#")) {
        Uri.parse("tel:" + Uri.encode(number))
    } else {
        Uri.fromParts("tel", number, null)
    }
    val extras = Bundle()
    
    val prefs = PreferenceManager(context)
    if (contactId != null) {
        prefs.setLastUsedNumber(contactId, number)
    }

    var preferredHandle = accountHandle
    if (preferredHandle == null) {
        val accounts = if (checkPhonePermission(context)) {
            runCatching { telecomManager.callCapablePhoneAccounts }.noted { "phone: listing the SIMs" }.getOrDefault(emptyList())
        } else emptyList()

        preferredHandle = contactSim(prefs, accounts, number, contactId)

        if (preferredHandle == null) {
            val defaultSim = prefs.getInt("default_sim", 0)
            if (defaultSim > 0 && accounts.size >= defaultSim) {
                preferredHandle = accounts[defaultSim - 1]
            }
        }
    }

    if (preferredHandle != null) {
        extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, preferredHandle)
    }

    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
        Journal.note {
            "placing a call: Telecom told of it, SIM " + when {
                accountHandle != null -> "chosen for this call"
                preferredHandle != null -> "of the contact, or the default one of the settings"
                else -> "left to the phone"
            }
        }
        telecomManager.placeCall(uri, extras)
    } else {
        Journal.note { "placing a call: not allowed to, handed to the phone app" }
        val intent = Intent(Intent.ACTION_DIAL, uri)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        context.startActivity(intent)
    }
}

/** Hands [intent] to another app, or says that the phone has none for it. */
fun openInAnotherApp(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        Journal.failed(e) { "opening another app" }
        Toast.makeText(context, R.string.no_app_for_it, Toast.LENGTH_LONG).show()
    }
}

/**
 * Opens a message to [number] in the SMS app chosen in Android. Named rather than left to Android,
 * where any other app that can write one may come first. [inOwnTask] for a screen that takes its task
 * with it when it closes.
 */
fun writeMessage(context: Context, number: String, inOwnTask: Boolean = false) {
    val message = Intent(Intent.ACTION_SENDTO, "smsto:$number".toUri())
    if (inOwnTask) message.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(Intent(message).setPackage(Telephony.Sms.getDefaultSmsPackage(context)))
    } catch (e: Exception) {
        Journal.failed(e) { "opening the SMS app" }
        openInAnotherApp(context, message)
    }
}

fun openLink(context: Context, link: String) {
    val uri = link.toUri()
    val action = if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW
    openInAnotherApp(context, Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun getAppVersion(context: Context): Pair<String, Long> {
    return try {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }

        val versionName = packageInfo.versionName ?: context.getString(R.string.label_unknown)
        val versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)

        Pair(versionName, versionCode)
    } catch (e: PackageManager.NameNotFoundException) {
        Journal.failed(e) { "phone" }
        Pair(context.getString(R.string.label_unknown), -1L)
    }
}

fun isAlreadyDefaultDialer(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(Context.ROLE_SERVICE) as RoleManager
        roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
    } else {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val defaultDialerPackage = telecomManager.defaultDialerPackage
        defaultDialerPackage == context.packageName
    }
}

fun getDefaultDialerIntent(context: Context): Intent {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(Context.ROLE_SERVICE) as RoleManager
        roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
    } else {
        Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
    }
}

fun processSecretCode(context: Context, fullCode: String): Boolean {
    val cleanNumber = fullCode.replace(" ", "")
    var code: String? = null

    if (cleanNumber.startsWith("*#*#") && cleanNumber.endsWith("#*#*") && cleanNumber.length > 8) {
        code = cleanNumber.substring(4, cleanNumber.length - 4)
    } else if (cleanNumber.startsWith("##") && cleanNumber.endsWith("#") && cleanNumber.length >= 4) {
        code = cleanNumber.replace("#", "")
    } else if (cleanNumber.startsWith("*#") && cleanNumber.endsWith("#") && cleanNumber.length >= 3) {
        code = cleanNumber.substring(2, cleanNumber.length - 1)
    }

    if (code.isNullOrEmpty()) return false

    var handled = false

    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            tm.sendDialerSpecialCode(code)
            handled = true
        }
    } catch (e: Exception) {
        Journal.failed(e) { "phone" }
    }

    try {
        val actionSecretCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            TelephonyManager.ACTION_SECRET_CODE
        } else {
            "android.telephony.action.SECRET_CODE"
        }
        val intent1 = Intent(actionSecretCode).apply {
            data = Uri.parse("android_secret_code://$code")
        }
        context.sendBroadcast(intent1)
        handled = true
    } catch (e: Exception) {
        Journal.failed(e) { "phone" }
    }

    try {
        val intent2 = Intent("android.provider.Telephony.SECRET_CODE").apply {
            data = Uri.parse("android_secret_code://$code")
        }
        context.sendBroadcast(intent2)
        handled = true
    } catch (e: Exception) {
        Journal.failed(e) { "phone" }
    }

    when (code) {
        "4636" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.android.settings", "com.android.settings.Settings\$TestingSettingsActivity"),
                Intent(Intent.ACTION_MAIN).setClassName("com.android.settings", "com.android.settings.RadioInfo"),
                Intent("android.intent.action.MAIN").setClassName("com.android.settings", "com.android.settings.TestingSettings")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "07" -> {
            val targets = listOf(
                Intent("android.settings.REGULATORY_INFO"),
                Intent(Intent.ACTION_MAIN).setClassName("com.android.settings", "com.android.settings.Settings\$RegulatoryInfoActivity")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "0", "0*" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.hwmoduletest", "com.sec.android.app.hwmoduletest.HwModuleTest"),
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.factory", "com.sec.factory.main"),
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.ServiceModeApp")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "0228" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.BatteryStatus"),
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.ServiceModeApp")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "9900" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.SysDump", "com.sec.android.SysDump.SysDump")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "1234" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.VersionInfo")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "0808" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.parser", "com.sec.android.app.parser.UsbSettings"),
                Intent(Intent.ACTION_MAIN).setClassName("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.UsbSettings")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "800", "808", "888", "899", "6776" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.oplus.logkit", "com.oplus.logkit.LogKitMainActivity"),
                Intent(Intent.ACTION_MAIN).setClassName("com.oplus.engineermode", "com.oplus.engineermode.Engineermode"),
                Intent(Intent.ACTION_MAIN).setClassName("com.oneplus.factorymode", "com.oneplus.factorymode.FactoryModeMain")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "2846579", "0000" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.huawei.projectmenu", "com.huawei.projectmenu.ProjectMenu"),
                Intent(Intent.ACTION_MAIN).setClassName("com.huawei.settings.projectmenu", "com.huawei.settings.projectmenu.ProjectMenu")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "2486" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.motorola.cqatest", "com.motorola.cqatest.CQATest")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "7378423" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.sonyericsson.android.servicemenu", "com.sonyericsson.android.servicemenu.ServiceMenu")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "3646633" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.mediatek.engineermode", "com.mediatek.engineermode.EngineerMode")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "6484", "64663" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.miui.cit", "com.miui.cit.CitLauncherActivity"),
                Intent(Intent.ACTION_MAIN).setClassName("com.miui.cit", "com.miui.cit.CitTestActivity")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "225" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.android.providers.calendar", "com.android.providers.calendar.CalendarDebugActivity")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "426" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.google.android.gms", "com.google.android.gms.gcm.GcmDiagnostics"),
                Intent(Intent.ACTION_MAIN).setClassName("com.google.android.gms", "com.google.android.gms.cloudmessaging.CloudMessagingDiagnostics")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
        "759" -> {
            val targets = listOf(
                Intent(Intent.ACTION_MAIN).setClassName("com.google.android.apps.rlz", "com.google.android.apps.rlz.DebugActivity"),
                Intent(Intent.ACTION_MAIN).setClassName("com.google.android.partnersetup", "com.google.android.partnersetup.RlzDebugActivity")
            )
            for (target in targets) {
                try {
                    target.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    context.startActivity(target)
                    handled = true
                    break
                } catch (e: Exception) {
                    Journal.failed(e) { "phone" }
                }
            }
        }
    }

    return handled
}
