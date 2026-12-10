package com.withkolan.iqraa

import android.content.Context

/**
 * Texte der App außerhalb der Seite (Benachrichtigungen, Hinweise) in der Sprache, die in der App gewählt ist.
 * Die Seite meldet die Sprache über IqraaNative.setUiLanguage("ar" | "de" | "en" | "fr").
 */
object UiText {
    private const val PREFS = "iqraa_ui"

    private val TEXTS: Map<String, Map<String, String>> = mapOf(
        "channel_playback" to mapOf("ar" to "التشغيل", "de" to "Wiedergabe", "en" to "Playback", "fr" to "Lecture"),
        "channel_reminder" to mapOf("ar" to "تذكير الورد", "de" to "Leseplan-Erinnerung", "en" to "Reading plan reminder", "fr" to "Rappel du plan de lecture"),
        "stop" to mapOf("ar" to "إيقاف", "de" to "Stopp", "en" to "Stop", "fr" to "Arrêter"),
        "app" to mapOf("ar" to "اقرأ", "de" to "Iqraa", "en" to "Iqraa", "fr" to "Iqraa"),
        "restart" to mapOf("ar" to "جارٍ إعادة تشغيل اقرأ …", "de" to "Iqraa wird neu gestartet …", "en" to "Restarting Iqraa …", "fr" to "Redémarrage d’Iqraa …"),
        "tts_missing" to mapOf("ar" to "صوت هذه اللغة غير مثبت. ثبّته من إعدادات أندرويد ← إخراج تحويل النص إلى كلام", "de" to "Stimme für diese Sprache fehlt. Bitte in den Android-Einstellungen unter „Sprachausgabe“ installieren", "en" to "No voice installed for this language. Install it in Android settings under “Text-to-speech output”", "fr" to "Aucune voix installée pour cette langue. Installez-la dans les paramètres Android, « Synthèse vocale »"),
        "tts_none" to mapOf("ar" to "لا توجد خدمة تحويل النص إلى كلام على هذا الجهاز", "de" to "Auf diesem Gerät ist keine Sprachausgabe verfügbar", "en" to "No text-to-speech engine available on this device", "fr" to "Aucun moteur de synthèse vocale disponible sur cet appareil"),
        "back_exit" to mapOf("ar" to "اضغط مرة أخرى للخروج", "de" to "Nochmal zurück zum Beenden", "en" to "Press back again to exit", "fr" to "Appuyez encore sur retour pour quitter")
    )

    fun setLanguage(ctx: Context, lang: String) {
        if (lang in setOf("ar", "de", "en", "fr")) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lang", lang).apply()
        }
    }

    fun get(ctx: Context, key: String): String {
        val lang = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", null) ?: "de"
        val m = TEXTS[key] ?: return key
        return m[lang] ?: m["de"] ?: key
    }
}
