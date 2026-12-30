# 🤝 Contributing to AukDialer

Thanks for your interest in contributing to **AukDialer**! 🚀

---

## 🐛 Reporting a bug

First check that it hasn't been reported already, then give as many details as possible:

* 📱 Phone, Android version, manufacturer skin or ROM, and AukDialer version
* 📶 Number of SIM cards, carrier and country
* 🔁 Steps to reproduce, what you expected and what actually happened
* 🖼️ Screenshots, and Logcat logs if the problem keeps happening
* 🔎 Depending on the case: Bluetooth or car kit, Shizuku version for call recording, the account the contact is saved in
* 📬 Visual voicemail: attach the diagnostics (Settings → Voicemail → **Copy diagnostics**), it's what makes it possible to support your carrier. It contains no password and none of your callers' numbers.

> [!WARNING]
> A Phone app shows personal data. Before posting a screenshot or logs, **hide your contacts' numbers, names and messages**. **Screenshot mode** (Settings) does it for you.

---

## 💡 Suggesting a feature

Ideas are welcome! Open an issue describing **the need**: what you want to do and what stops you today.

---

## 🔧 Pull requests

Pull requests are welcome! 🎉 One pull request = one clear change. Several small ones are better than a big one.

* 📞 Never break the essentials: placing, receiving and hanging up a call
* 🌐 Write new texts in English first, then translate them into every language in a separate last commit (see [TRANSLATING.md](TRANSLATING.md))
* ✅ `./gradlew assembleDebug lintDebug testDebugUnitTest` must pass
* ✍️ Signed commits are optional, but welcome

**📝 The description** must be understandable by any reader, even without any knowledge of code: the problem, what changes for the user, and how it was tested. **Code is not discussed there**: it is looked at during the review. The goal is that anyone browsing the history of pull requests understands what each one is about.

---

## 🎨 The interface

**The interface matters as much as the engine, and it has to be premium: every detail counts.** A change that works but does not look polished will not be accepted.

* 📐 Alignment, spacing, sizes and colors: everything must be clean and consistent with the rest of the app
* 📱 Check it on a **narrow screen, 360 dp wide**: many phones are, while Pixel emulators are wider (411 dp) and hide problems. On a 1080 px wide emulator: `adb shell wm density 480`, then `adb shell wm density reset`
* 🌍 Check it in a language with long words, such as French, German or Russian: that is where texts get cut
* 🌗 Check every screen you touch in light and dark, with and without the glass effect, and with a large text size
* 👆 Use it for real: scroll, select, open, close, go back, change the settings around it
* 🎞️ Animations must be smooth, without jumps or flicker, when closing as well as when opening
* 🔍 Look at your own screenshots at full size: uneven spacing, a button out of line, a cut text. If you can see it, it isn't finished
* 🖼️ Attach these screenshots, or a short video for anything that moves

---

## 🤖 With the help of an AI

Using an AI (Claude, ChatGPT, Copilot...) to contribute is **welcome**, and it can write the description too, as long as it follows the rule above. Have it read [AGENTS.md](AGENTS.md) first, and say in the pull request which AI was used.

**You are the author**: an AI must never appear as the author or co-author of a commit. Some tools add a `Co-Authored-By` line on their own: check your commits before sending them.

**An AI saves a considerable amount of time: put a good part of it back into testing and going back and forth with it.** A prompt followed by a pull request brings nothing, anyone can do that. Careful work with an AI, tried, corrected and started over until it is clean, is much rarer, and that is what has value here. A flaw visible on first use must be found by you, not during the review.

What is not welcome is **AI slop**: a generated change sent without being really tested.

* 📱 Test on a real phone with a SIM card: "it compiles" or "the AI says it works" are not tests
* 🔁 Test the case you changed, but also the essentials around it: incoming call, outgoing call, hanging up from both sides
* ⏳ Take your time: telephony on Android is finicky, and a bug can take a while to show up
* 📋 In the description, say exactly what you did (phone, Android version, carrier, scenarios tried), not just "it works", and what you could not test

A pull request without serious testing will be **closed without review**.

---

## 🙏 Thanks

Every bug report, idea, translation or fix helps the project, even the smallest. 🚀
