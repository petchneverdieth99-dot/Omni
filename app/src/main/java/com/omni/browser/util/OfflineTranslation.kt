package com.omni.browser.util

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 23.0: on-device translation with Google ML Kit. Each language is a model the phone downloads
 * once (Settings > Offline languages). A page is translated on the phone when both its language
 * and the target language are downloaded; otherwise the online service is used, as before.
 *
 * Every function here blocks, so call them from a worker thread only.
 */
object OfflineTranslation {

    private const val WAIT_SECONDS = 25L
    private const val MAX_TRANSLATORS = 4

    /** 24.0: one cached engine per language pair; [ready] is set once its model is confirmed on the phone. */
    private class Entry(val translator: Translator) {
        @Volatile var ready = false
    }

    private val translators = LinkedHashMap<String, Entry>()
    private val lock = Any()

    private val identifier by lazy { LanguageIdentification.getClient() }

    /** Every language the on-device engine knows, as (code, English name), sorted by name. */
    fun languages(): List<Pair<String, String>> =
        TranslateLanguage.getAllLanguages()
            .map { code -> code to nameOf(code) }
            .sortedBy { it.second }

    /** The English name of a language code ("th" becomes "Thai"). */
    fun nameOf(code: String): String = when (code) {
        // 25.0: the two Chinese scripts have the same English name in the locale tables
        "zh-Hant" -> "Chinese (traditional)"
        "zh", "zh-Hans" -> "Chinese (simplified)"
        else -> try {
            Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
        } catch (t: Throwable) {
            code
        }
    }

    /**
     * Maps any language tag ("zh-CN", "pt-BR", "en_US") to the code the engine uses, or null when
     * the engine has no such language.
     */
    fun codeFor(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val clean = tag.trim().replace('_', '-')
        TranslateLanguage.fromLanguageTag(clean)?.let { return it }
        return TranslateLanguage.fromLanguageTag(clean.substringBefore('-'))
    }

    /** The codes whose models are on this phone. */
    fun downloaded(): Set<String> = try {
        val models = Tasks.await(
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java),
            WAIT_SECONDS,
            TimeUnit.SECONDS
        )
        models.map { it.language }.toSet()
    } catch (t: Throwable) {
        emptySet()
    }

    /** Downloads one language's model. True when it is on the phone afterwards. */
    fun download(code: String): Boolean = try {
        val model = TranslateRemoteModel.Builder(code).build()
        Tasks.await(
            RemoteModelManager.getInstance().download(model, DownloadConditions.Builder().build()),
            10,
            TimeUnit.MINUTES
        )
        true
    } catch (t: Throwable) {
        false
    }

    /** Removes one language's model from the phone. */
    fun delete(code: String): Boolean = try {
        val model = TranslateRemoteModel.Builder(code).build()
        Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model), WAIT_SECONDS, TimeUnit.SECONDS)
        true
    } catch (t: Throwable) {
        false
    }

    /** One text translated on the phone. Null when the model is missing or the engine failed. */
    fun translate(source: String, target: String, text: String): String? = try {
        val entry = translatorFor(source, target)
        // 24.0: as in Google's sample, the model is confirmed before the first text (it is on the
        // phone, so this does not need the network); without it the engine can fail on a cold start
        if (!entry.ready) {
            Tasks.await(entry.translator.downloadModelIfNeeded(), WAIT_SECONDS, TimeUnit.SECONDS)
            entry.ready = true
        }
        val result = Tasks.await(entry.translator.translate(text), WAIT_SECONDS, TimeUnit.SECONDS)
        result?.takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
        null
    }

    /** The language of [sample], or null when the engine cannot tell. */
    fun identify(sample: String): String? = try {
        val code = Tasks.await(identifier.identifyLanguage(sample), WAIT_SECONDS, TimeUnit.SECONDS)
        if (code.isNullOrBlank() || code == "und") null else codeFor(code)
    } catch (t: Throwable) {
        null
    }

    private fun translatorFor(source: String, target: String): Entry {
        synchronized(lock) {
            val key = "$source>$target"
            translators[key]?.let { return it }
            if (translators.size >= MAX_TRANSLATORS) {
                translators.values.forEach {
                    try {
                        it.translator.close()
                    } catch (t: Throwable) {
                        // already closed
                    }
                }
                translators.clear()
            }
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(target)
                .build()
            val created = Entry(Translation.getClient(options))
            translators[key] = created
            return created
        }
    }
}
