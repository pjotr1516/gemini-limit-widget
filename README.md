# AI limiti – Android widget za Gemini i Claude (FOSS, MIT)

Widget za početni ekran koji pokazuje koliko je potrošeno od **5-satnog** i **nedeljnog** limita za **Gemini** i **Claude**, sa trakama, vremenom reseta i bojom (zeleno → crveno). Kad neki limit pređe prag (podrazumevano **80%**), telefon zavibrira i stigne obaveštenje – jednom po prozoru, ponovo tek posle reseta.

Nije zvanična aplikacija ni Googlea ni Anthropica. Nijedan nema javni API za ove limite, pa aplikacija čita iste stranice koje vidiš u pregledaču:
- Gemini: `gemini.google.com/usage`
- Claude: `claude.ai/settings/usage` (isti JSON koji ta stranica koristi: `/api/organizations/{id}/usage`)

## Kako radi

- **LoginActivity**: jednom se prijaviš na Google i na claude.ai u WebView-u unutar aplikacije. Kolačići ostaju u aplikaciji na telefonu.
- **UsageWorker**: na svakih 15 minuta (najkraće što Android dozvoljava) i na dodir ikonice za osvežavanje učitava stranicu sa limitima u nevidljivom WebView-u.
- **Scripts.kt**: za Gemini čita procente preko `data-test-id="gxu-currently"` / `gxu-weekly`, a ako ih nema, pretražuje tekst stranice (radi i na engleskom i na srpskom); za Claude poziva JSON sa stranice podešavanja.
- **Alerts**: vibracija + obaveštenje kad se pređe prag; prag menjaš u aplikaciji.
- **Ručni unos**: ako automatsko čitanje ne radi, upišeš procente u aplikaciji i widget ih prikazuje.

Nema servera, analitike ni reklama. Podaci se čuvaju samo u `SharedPreferences` na telefonu.

## Build

### Opcija A – GitHub (bez računara sa Android Studiom)
1. Napravi novi repo na GitHubu i uploaduj sve fajlove iz ovog foldera.
2. Otvori **Actions** → workflow „Build APK“ se pokreće sam (ili ga pokreni sa *Run workflow*).
3. Kad se završi, preuzmi `gemini-limit-widget-apk` iz *Artifacts*, raspakuj i instaliraj `app-debug.apk` na telefon (dozvoli instalaciju iz nepoznatih izvora).

### Opcija B – Android Studio
Otvori folder u Android Studiju (Ladybug ili noviji), sačekaj Gradle sync i pokreni na telefonu.

## Upotreba
1. Otvori aplikaciju „AI limiti“ i dozvoli obaveštenja.
2. **Prijavi se na Gemini**, pa **Gotovo**. Isto za **Claude** (za Claude je najsigurnija prijava emailom i kodom).
3. Servis koji ne koristiš isključi kvačicom „Prikaži u widgetu“.
4. Dugo pritisni početni ekran → Vidžeti → „AI limiti“.
5. **Probaj alarm** da proveriš vibraciju.

## Poznata ograničenja
- Google ponekad blokira prijavu iz ugrađenog WebView-a („This browser may not be secure“). Aplikacija se predstavlja kao običan Chrome, što obično prolazi, ali nije garantovano.
- Ako Google ili Anthropic promene stranicu sa limitima, ažuriraj `Scripts.kt`.
- Prijava na claude.ai preko „Continue with Google“ može biti blokirana u WebView-u; koristi email.
- Android može da odloži pozadinsko osvežavanje kad je baterija u štednji.

Pristup čitanju stranice je preuzet od open-source ekstenzije [gemini-usage-bar](https://github.com/Zandaland/gemini-usage-bar).
