---
name: translations
description: Add, change or check the launcher's texts and their translations (strings.xml in eight languages), add a new language, or check screens in other languages, date orders and 12/24-hour formats. Use whenever a user-visible text is added or reworded, and for requests to translate, to add a language or to check the languages.
---

# Texts and translations

Texts live in `app/src/main/res/values/strings.xml` (English, the original) and
`values-<lang>/strings.xml` for de, fr, es, it, nl, pl, pt. English and German are written by
hand; the others are machine translations nobody has reviewed. The README says so; keep it true.

## Adding or changing a text

1. Add it to `values/strings.xml` **and all seven translations** in the same change. A missing
   translation falls back to English in the middle of a translated screen.
2. German by yourself. For the other six, translate yourself for a few strings; for many, start
   one `translator` agent per language in parallel (one message, six Agent calls).
3. Run the check; it must end with every language "ok":

   ```bash
   python3 .claude/skills/translations/check_strings.py
   ```

4. Build (`./gradlew -q testDebugUnitTest assembleDebug`): an unescaped apostrophe or a broken
   placeholder fails here at the latest.
5. Long words break layouts. If the text sits in the head line, on a button or in a narrow column,
   look at it on the tablet in German, French and Polish (tablet skill, `lang fr-FR null`).

## Rules for the texts

- Placeholders (`%1$s`, `%1$d`, `%%`) stay exactly as in the original, in number and kind.
- Apostrophes are written `\'`. French needs many.
- Keep product and entity names as they are: KioLauncher, KioLauncher Phone, Home Assistant,
  Music Assistant, Squeezelite, MQTT, SIP. The **names of Home Assistant entities** (`entity_…`) are
  translated; their ids come from the English names in `mqtt/Discovery.kt` and stay the same.
- Short labels stay short: the head line has room for about ten letters per button; what does not fit goes into its "More" menu.
- Plain words, the tone of the English original; informal address where the language has one
  (German "du").
- `app_name` is not translated.

## Adding a language

1. `values-<lang>/strings.xml` with all texts (a `translator` agent does this well).
2. `values-<lang>/locale.xml` with `<string name="ui_language" translatable="false"><lang></string>`.
   Dates and weekdays follow this value, not the system language, so that a screen never mixes
   two languages. Without the file, dates come out in English.
3. Check, build, and look at the head line, the alarm page and the settings on the tablet.
4. Add the language to the lists in `README.md` and `docs/user-guide.md`, with the note that it
   is machine-made unless a native speaker has reviewed it.

## Dates, times, digits

All of it goes through `ui/clock/TimeFormat.kt`:

- `TimeFormat.locale` for anything shown in words (weekdays, months); `Locale.ROOT` for anything
  technical (JSON, MQTT payloads, the drawn clock digits). Never the default locale: it produces
  Arabic-Indic digits in payloads on an Arabic tablet.
- 12 or 24 hours comes from Android's setting (`TimeFormat.is24`), not from the language.
  `TimeFormat.text(hour, minute)` gives the full time, `digits` + `suffix` the parts.
- Date order comes from `TimeFormat.date(skeleton, fallback)`.
- The first day of the week follows the locale (Sunday in the US).
- Right-to-left: the interface mirrors; clocks with digit groups are forced left-to-right.

## Checking other languages on the tablet

`lang <tag> <12|24|null>` sets a per-app language without touching the system. Worth a look:
`en-US 12` (AM/PM, Sunday first), `en-GB`, `fr-FR`, `pl-PL` (long words), `ar-EG 12`
(right-to-left), and one language without a translation such as `sv-SE` (must be English
throughout, date included). Put it back with `lang "" null`.
