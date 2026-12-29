# Translating AukDialer

Thank you for helping translate AukDialer into your language.

## Where translations live

- Source strings, in English: [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml)
- Translations: `app/src/main/res/values-<locale>/strings.xml`
  (for example `values-pl-rPL/strings.xml` for Polish, `values-de-rDE/strings.xml`
  for German)

## Rules

- Address the user formally or impersonally, never familiarly: "vous" in French,
  "Sie" in German, "usted" in Spanish, "вы" in Russian, "您" in Chinese.
- Leave the `name` attributes unchanged and keep any format placeholders (`%1$s`,
  `%d`, `\n`, `\'`) intact.
- Do not translate strings marked `translatable="false"`.
- No em dash.

## Correcting a translation

Some translations were made with the help of an AI. If you speak the language and a
text sounds wrong, a correction is welcome, even for a single word.

## Adding a language

1. Copy `app/src/main/res/values/strings.xml` to
   `app/src/main/res/values-<locale>/strings.xml`.
2. Translate every text: a language must be complete, the tests check it.
3. Add the language to the lists in `TextsTest` and `TextFitTest`.
4. Read the result in the app, on a phone, including with a large text size.
5. Open a pull request.

The new language appears on its own in Android's per-app language picker.

## Translating the texts of a change

When a pull request adds texts, write them in English only while developing. At the
end, translate them into every language, in a last commit that holds nothing but the
translations.
