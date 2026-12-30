# Instructions for AI agents

AukDialer is a Phone app for Android, written in Kotlin and Jetpack Compose. People rely on it to call: placing, receiving and hanging up a call must never break.

Read [CONTRIBUTING.md](CONTRIBUTING.md) and [TRANSLATING.md](TRANSLATING.md) too.

## Before you start
- Start from today's `main`, and check that nobody has already done or started the same thing (issues, discussions, open and merged pull requests).
- Read the code concerned before changing it. Do not guess.
- Reproduce a bug before fixing it, and fix its cause, not its effects.

## The change
- One change per pull request. No refactoring or "improvement" nobody asked for.
- Send only the files the change needs. No working files of yours (plans, notes, screenshots, settings). Do not touch the `.github/` folder, the version or the changelog.
- No new dependency without asking first.
- If an attempt fails, remove everything it added.

## Code
- Reuse the existing functions. No duplicated or dead code.
- Few comments, short, saying why.
- Android 10 is the minimum: check which version each system function needs.
- No contact lookup, database or image reading on the main thread, above all during a call.
- No dependency on a Google service, no ads, no tracking.
- Debug tools and logs only behind `BuildConfig.DEBUG_TOOLS` (`BuildConfig.DEBUG` is always false here). Never a name, a number or a message in the journal.

## Interface
- The interface matters as much as the code and has to be premium: a change that works but does not look polished is refused.
- Before creating a screen or a component, look at how the app already does it, and reuse its components, colors, shapes, spacing and animations.
- Look at the real result in screenshots, at full size, not only at the code: alignment, centering, spacing, cut texts, contrast.
- Check it on a narrow screen, 360 dp wide (`adb shell wm density 480` on a 1080 px wide emulator, then `adb shell wm density reset`), and in a language with long words (French, German, Russian).
- Use it for real: scroll, select, go back, change the settings around it. Film what moves, closing included.
- Check it in light and dark, with and without the glass effect, with a large text size, and in every state (empty, loading, selection, error).
- A new style is an option: the default look does not change.

## Texts
- Every text goes through Android's translation system (i18n), never written directly in the code.
- While developing, write the texts in English only, in `values/strings.xml`.
- Once everything else is done, translate them into every language already there, in one dedicated commit, the last of the pull request, with nothing else in it. If the texts change afterwards, make another separate translation commit.
- Always address the user formally or impersonally, in every language ("vous", "Sie", "usted", "вы", "您").
- No em dash.

## Tests
- `./gradlew assembleDebug lintDebug testDebugUnitTest` must pass.
- Every fix comes with a test that fails without it. Reuse the tools in `app/src/test/java/auk/dialer/vroot/testing/`.
- If a test fails, check whether it also fails on `main` without the change. If it does, say so in the pull request and leave it alone. Otherwise fix the change, not the test.

## Before sending
- The first version that works is a starting point. Read the whole change again, look for what is wrong, fix it, start over.
- Ask the contributor to try the result on their phone, with a SIM card. Give them the precise list of what to check, and act on what they report.
- Do not offer to open the pull request until they have done so.

## Commits
- An AI must never appear as the author or co-author of a commit: no `Co-Authored-By` line and no "Generated with" mention, even if your tool adds them by default. The author is always the contributor.
- Signed commits are optional, but welcome.
- Short title, in English, saying what changes for the user.
- Squash draft commits before sending: each commit stays in the history.
- No personal data in the code, tests, logs or screenshots: use made-up examples.

## Pull request description
- Follow the template, in words anyone can understand.
- Never tick or describe a test that did not take place.
- Never claim a performance gain without a measurement.
