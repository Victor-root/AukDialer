# 📋 Changelog

## 🚀 v0.9.9-alpha (2027-01-02)

Android 10 and 11, Chinese, new styles for the bars, and a say in what happens when each contact calls. Thanks to [Catalyst126](https://github.com/Catalyst126) and [azip52](https://github.com/azip52) for their code, and to [nesquix](https://github.com/nesquix) and [christubuntu](https://github.com/christubuntu) for their ideas and tests.

### ✨ Added
- **Android 10 and 11** are supported.
- **Simplified and Traditional Chinese**, with contacts found by pinyin on the dial pad.
- **Styles for the header and the bottom bar**: attached, floating or minimal, chosen on one page with a preview.
- **When a contact calls**: ring, send to voicemail, or answer and hang up at once.
- **A SIM for each contact**, a color for each SIM, and the SIM picked right on the call button.
- **Answer with volume up**, as an option.
- Choose where new contacts are saved.

### 🔄 Changed
- **Automatic speaker**: more reliable, works with a Bluetooth device connected, and can start every call on the speaker.
- Contacts and the dial pad open at once from other apps.
- Visual voicemail knows more carriers, and deletes messages at the carrier too.
- Call recording says when Android mutes the call, and no longer keeps an empty file.

### 🐛 Fixed
- Various fixes.

## 🚀 v0.9.8-alpha (2026-12-24)

Fake calls, a floating call bubble, number tags and hidden contacts. Most of it comes from the ideas and tests of [nesquix](https://github.com/nesquix), [#9](https://github.com/Victor-root/AukDialer/discussions/9), thank you.

### ✨ Added
- **Fake call**, to get out of a situation: pick the caller, the delay and even a voice, then start it from the app, the volume buttons, a quick settings tile or the app icon.
- **Floating call bubble** over the other apps, which can also answer when an app fills the screen.
- **Tags on unsaved numbers**, with a color and an optional duration.
- **Hidden private contacts**, behind the phone's own lock. A contact that stops being private returns to the account it came from.
- **Call screen buttons** can be rearranged, and call buttons can have their own color.
- **Speaker to earpiece** at the ear, as an option.

### 🔄 Changed
- **Much smoother welcome screen**.
- New notification icons, and settings icons with their own colors and shape.
- Translations completed in every language.
- Android's automatic backup is off for the app's data.

### 🐛 Fixed
- Various fixes.

## 🚀 v0.9.7-alpha (2026-12-18)

A glass look across the app, settings you can search, and smoother motion on modest phones.

### ✨ Added
- **Glass effect**, an option in the interface settings: the headers, bottom bar, side menu, sheets, dial pad, floating buttons and call controls float over the content like frosted glass.
- **Search in the settings**, from the home header, leading straight to the option found.
- **Headers can hide while scrolling**, with or without the glass effect.
- **Bar colour slider**, from plain to fully tinted with the theme's color.

### 🔄 Changed
- **Smoother animations and transitions**, above all on modest phones, and lighter animated call backgrounds.
- The side menu slides open without bouncing.
- Tools and libraries updated.

### 🐛 Fixed
- Various fixes.

## 🚀 v0.9.6-alpha (2026-12-13)

Sort your lists, and a much smoother app.

### ✨ Added
- **Sorting** for Recents, Contacts, Favorites, Voicemail and Recordings, in a menu that opens from the top or the bottom of the screen, as you choose. Contacts' storage and account filters moved into it too. Contacts can be sorted by last name. Thanks to [Rorschach1010](https://github.com/Rorschach1010), [#5](https://github.com/Victor-root/AukDialer/issues/5).
- **Favorites can be shown as rows**, like the contacts.
- Callers known only by number get a color of their own.

### 🔄 Changed
- **Smoother transitions** between screens, tabs, search and contact pages, and a header that grows and shrinks in one movement.

### 🐛 Fixed
- Various fixes.

## 🚀 v0.9.5-alpha (2026-12-11)

A fuller call screen: SIM names, forwarded and withheld callers, and nothing cut off, even with long names. Material You follows the color you picked, and visual voicemail plays on more phones.

### ✨ Added
- **SIM names**: the call screen, notifications and screen readers say a SIM by the name set in Android's settings. The settings can show that name beside each SIM's icon and rename every SIM.
- **Withheld, unknown and payphone callers are named as such**, on the call screen, in notifications and in recordings, and there is no Message button when there is no number to text back.
- **Forwarded calls in the status bubble**, with a round badge in the theme's color, and the SIM beside the call duration.
- **Call back a voicemail's sender** from its menu.

### 🐛 Fixed
- **Material You ignored the color you picked** in Android's style settings and took the wallpaper's instead. Thanks to [RagibHasin](https://github.com/RagibHasin).
- **Visual voicemail audio did not play on some phones**, such as Honor with Bouygues Telecom: the app now asks the phone's own voicemail service to download the message first. Thanks to [nesquix](https://github.com/nesquix).
- **Nothing is cut or overlaps on the call screen** with long names, large text, small screens, two calls, forwarding or SIM names, in light and dark.

### 🔄 Changed
- **The in-call keypad fills the room under its header**, with keys shaped like the dial pad's.
- **The other call's card is simpler**: only hang up stays on it, and tapping the card swaps calls.
- A deleted voicemail leaves the list at once, and its SIM shows as a small card in its color, only with two SIMs.

## 🚀 v0.9.4-alpha (2026-12-08)

Visual voicemail listens to more carriers, and the app icon can be black, white or monochrome.

### ✨ Added
- **Black, white and monochrome app icons**, with a preview of the icon when you pick its color. Thanks to [Catalyst126](https://github.com/Catalyst126).

### 🐛 Fixed
- **Visual voicemail ignored the answer of some carriers**, such as one sent as a plain text SMS. It may help Bouygues Telecom, which also gets the client name it expects. Still experimental.

## 🚀 v0.9.3-alpha (2026-12-08)

Forwarded calls say so, and visual voicemail tries harder with carriers that stay silent.

### ✨ Added
- **Forwarded calls are marked** on the call screen, with the number they were forwarded from when the carrier gives it.

### 🔄 Changed
- **Visual voicemail setup asks the carrier to switch the mailbox on** when it does not answer the first request, as Android's own phone app does. It may help carriers that stayed silent, such as Bouygues Telecom. Still experimental.

## 🚀 v0.9.2-alpha (2026-12-02)

A new welcome screen, a smoother app, and call recordings that survive an uninstall.

### ✨ Added
- **New welcome screen**: a few short steps to set the app up, each showing the real app as you choose. Colors, navigation and tabs, call screen, avatars, call recording and visual voicemail.
- **Recordings kept after uninstalling**: they now go to Recordings/AukDialer. The settings can keep them in the app's private folder or a folder of your choice instead.
- **Dial pad tone volume**, and no tones in silent or vibrate mode.

### 🔄 Changed
- **Smoother**: scrolling and going back to the main screen, and the first use of each screen after an update.
- **Visual voicemail setup says whether it works**, instead of only sending the request. Still experimental: contributions for carriers that do not work yet are welcome.
- **Tabs are reordered by dragging** a handle.
- **Violet is the default color** instead of Material You.

### 🐛 Fixed
- **Hidden callers** are named as such, no longer shown as "-1".
- **A new contact** offers an account added while the app was open.
- Various small fixes.

## 🚀 v0.9.1-alpha (2026-11-25)

A side menu to choose instead of the bottom bar, neutral bars and faster pages.

### ✨ Added
- **Side menu**: the tabs can move to a menu that opens from the left, instead of the bottom bar. It also leads to blocked numbers, private contacts, speed dial, backup, screenshot mode and settings. Optionally, it opens with a swipe from the first tab.
- **Neutral bars**: the header, status bar and navigation bar in white or black instead of the accent color.

### 🔄 Changed
- **The contact page opens smoothly** and shows the contact's name in the header.
- **Call recordings show up at once**, like voicemail.
- **The missed call notification names the SIM** only when the phone has several.

### 🐛 Fixed
- **No more notification for calls blocked by a spam blocking app** (Saracroche, for instance): that app decides whether to tell you.
- Various small fixes.

## 🚀 v0.9.0-alpha (2026-11-21)

The first public release of AukDialer: a modern, free and open-source Phone app for Android, with no ads, no tracking and no Google services.

### ✨ Highlights
- **Customizable call screen**: animated, plain, gradient or photo backgrounds, and four ways to answer.
- **Call recording** through Shizuku.
- **T9 search**, filterable call history, encrypted private contacts and call blocking.
- **Customizable from end to end**: Material You colors or 20 colors of your choice, and the app icon on your home screen can take the same color. AMOLED mode, 11 avatar shapes, Material 3 Expressive design.
- **Edge to edge mode**, optional: the app draws under the status and navigation bars, and the header folds away as you scroll.
- **Real contact management**: addresses, birthdays and other dates, kept on the phone or synced with your Google account, and shown in your own date format.
- **Screenshot mode**: hides names, numbers and photos, so a screenshot of a bug can be shared as is.
- **Visual voicemail** (experimental): only tested with one French carrier so far. If it doesn't work with yours, copy the diagnostics from Settings > Voicemail and attach them to an issue.
