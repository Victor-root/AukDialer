package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.util.withoutAccents
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSectionHeader
import auk.dialer.vroot.view.components.SearchEmptyState
import auk.dialer.vroot.view.components.SearchPrompt
import auk.dialer.vroot.view.components.rememberCallCapablePhoneAccounts
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import org.koin.compose.koinInject

/** A setting with its texts in the language on screen, and those texts as the search compares them. */
private class SearchableSetting(val entry: SettingEntry, val title: String, val supporting: String?, val path: String, extra: List<String>) {
    private val plainTitle = title.plain()
    private val plainText = (listOfNotNull(title, supporting, path) + extra).joinToString(" ").plain()

    /** How well this answers [words], lower being better, or null when one of them is nowhere in it. */
    fun rank(words: List<String>): Int? = when {
        !words.all { it in plainText } -> null
        plainTitle.startsWith(words.first()) -> 0
        words.all { it in plainTitle } -> 1
        words.any { it in plainTitle } -> 2
        else -> 3
    }
}

private fun String.plain(): String = withoutAccents().lowercase().replace('’', '\'')

/** The settings matching [query] in place of the settings' own list, each with the page it is on. */
@Composable
internal fun SettingsSearchResults(
    query: String,
    isDefaultDialer: Boolean,
    bodyPadding: PaddingValues,
    onOpen: (entry: SettingEntry, title: String) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val prefs = koinInject<PreferenceManager>()
    val focusManager = LocalFocusManager.current
    val simAccounts = rememberCallCapablePhoneAccounts()
    val settings = remember(resources, isDefaultDialer, simAccounts.size) {
        val hasSimCards = SimBadges.all(context, prefs).isNotEmpty()
        SettingsIndex.filter {
            when (it.requires) {
                null -> true
                SettingRequirement.NotDefaultDialer -> !isDefaultDialer
                SettingRequirement.SimCards -> hasSimCards
                SettingRequirement.SeveralSimCards -> simAccounts.size > 1
                SettingRequirement.Glass -> PreferenceManager.isGlassPossible
            }
        }.map { entry ->
            // A page is found under the one that leads to it, a row under its own.
            val pages = generateSequence(if (entry.isPage) entry.page.parent else entry.page) { it.parent }.toList().reversed()
            SearchableSetting(
                entry = entry,
                title = resources.getString(entry.title),
                supporting = entry.supporting?.let(resources::getString),
                path = (pages.drop(1).ifEmpty { pages }).joinToString(" › ") { resources.getString(it.title) },
                extra = entry.keywords.map(resources::getString)
            )
        }
    }
    val results = remember(settings, query) {
        val words = query.plain().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) emptyList()
        else settings.mapNotNull { setting -> setting.rank(words)?.let { it to setting } }.sortedBy { it.first }.map { it.second }
    }

    when {
        query.isBlank() -> SearchPrompt(
            title = stringResource(R.string.settings_search_title),
            hint = stringResource(R.string.settings_search_hint)
        )
        results.isEmpty() -> SearchEmptyState(hint = stringResource(R.string.settings_search_no_results_hint))
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = aukScrollContentPadding(16.dp, bodyPadding)
        ) {
            item {
                AukSectionHeader(title = stringResource(R.string.search_results_header), modifier = Modifier.padding(bottom = 8.dp))
            }
            itemsIndexed(results, key = { _, setting -> setting.entry.title.toLong() * 2 + if (setting.entry.isPage) 1 else 0 }) { index, setting ->
                AukExpressiveCardSegment(isFirst = index == 0, isLast = index == results.lastIndex) {
                    SettingsPageIcons(setting.entry.page) {
                        AukListItem(
                            headline = setting.title,
                            supporting = setting.supporting,
                            supporting2 = setting.path,
                            leadingIcon = setting.entry.icon,
                            onClick = {
                                // Left up, the keyboard would cover the page that opens.
                                focusManager.clearFocus()
                                onOpen(setting.entry, setting.title)
                            }
                        )
                    }
                }
            }
        }
    }
}
