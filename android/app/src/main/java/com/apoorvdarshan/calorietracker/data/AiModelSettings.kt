package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.AiBackupList
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId

/** The two setups in Settings, each with a primary and its backups. */
enum class AiModelGroup(internal val backupsKey: String) {
    PHOTOS("photoAIBackups"), TEXT("textAIBackups");

    /** The providers that can be picked here. */
    val providers: List<AIProvider> get() = if (this == PHOTOS) AIProvider.visionProviders else AIProvider.textProviders

    fun models(provider: AIProvider): List<String> = if (this == PHOTOS) provider.models else provider.textModels

    fun supportedModel(provider: AIProvider, model: String?): String =
        if (this == PHOTOS) provider.supportedModelOrDefault(model) else provider.supportedTextModelOrDefault(model)
}

/** One model with everything a request to it needs. */
class AiModelConfig(val provider: AIProvider, val model: String, val baseUrl: String, val apiKey: String?)

/**
 * The models chosen for the user's own keys, as saved. The rules for the backups are in
 * shared/ai-backups; the functions that change saved settings are in the companion, and all of it
 * works on plain [Preferences] so tests need no DataStore.
 */
data class AiModelSettings(
    private val photos: ModelChoice,
    private val text: ModelChoice,
    /** Whether Text & Chat uses the photo models with their backups, or a setup of its own. */
    val textUsesPhotoModels: Boolean,
    private val backups: Map<AiModelGroup, List<AiBackup>>,
    /** The servers of the primary models. A backup keeps its own. */
    private val servers: Map<AIProvider, String> = emptyMap(),
    /** The Custom model used before another photo primary was picked. */
    val lastCustomModel: String = ""
) {
    /** The setup that answers a request: text without a setup of its own uses the photo one. */
    fun group(photos: Int): AiModelGroup = if (photos > 0 || textUsesPhotoModels) AiModelGroup.PHOTOS else AiModelGroup.TEXT

    fun primary(group: AiModelGroup): ModelChoice = if (group == AiModelGroup.PHOTOS) photos else text

    /** The server of the primary models, which a new backup starts with. */
    fun server(provider: AIProvider): String = servers[provider] ?: provider.baseUrl

    /** The backups Settings lists: all but those of providers this version doesn't know. */
    fun shownBackups(group: AiModelGroup): List<AiBackup> = backups[group].orEmpty().filter { it.knownProvider != null }

    /** Why each of these backups would be passed over, or null when it is used. */
    fun skips(
        group: AiModelGroup, backups: List<AiBackup>, photos: Int = 0,
        hasKey: (AIProvider) -> Boolean, runsHere: (AIProvider) -> Boolean
    ): List<AiBackupPlan.Skip?> = AiBackupPlan.skips(
        candidate(primary(group)), backups.map { candidate(group, it, hasKey, runsHere) }, photos
    )

    /** The most photos the camera and picker offer. */
    fun photoLimit(hasKey: (AIProvider) -> Boolean, runsHere: (AIProvider) -> Boolean): Int {
        val group = AiModelGroup.PHOTOS
        val saved = backups[group].orEmpty()
        val skips = skips(group, saved, 0, hasKey, runsHere)
        return AiBackupPlan.photoLimit(
            candidate(primary(group)).photoLimit,
            saved.filterIndexed { index, _ -> skips[index] == null }.map { candidate(group, it, hasKey, runsHere).photoLimit }
        )
    }

    /** The models a request tries, in order, without those that can't answer it. Read it once per request. */
    fun requestModels(photos: Int, apiKey: (AIProvider) -> String?, runsHere: (AIProvider) -> Boolean): List<AiModelConfig> {
        val group = group(photos)
        val primary = primary(group)
        val saved = backups[group].orEmpty()
        val tries = AiBackupPlan.tries(
            candidate(primary),
            saved.map { backup -> candidate(group, backup, { !apiKey(it).isNullOrEmpty() }, runsHere) }, photos
        )
        return tries.map { index ->
            val choice = if (index == 0) primary else requireNotNull(choice(group, saved[index - 1]))
            val server = if (index == 0) server(primary.provider) else saved[index - 1].address
            AiModelConfig(choice.provider, choice.model, server, apiKey(choice.provider))
        }
    }

    private fun candidate(choice: ModelChoice) = AiBackupPlan.Candidate(
        choice.provider.name, choice.model, server(choice.provider), photoLimit = AIProvider.requestImageLimit(choice.provider, choice.model)
    )

    private fun candidate(
        group: AiModelGroup, backup: AiBackup, hasKey: (AIProvider) -> Boolean, runsHere: (AIProvider) -> Boolean
    ): AiBackupPlan.Candidate {
        val choice = choice(group, backup)
            ?: return AiBackupPlan.Candidate(backup.provider, backup.model, backup.server, isKnown = false)
        val provider = choice.provider
        return AiBackupPlan.Candidate(
            provider.name, choice.model, backup.address,
            isKnown = provider in group.providers,
            hasKey = !provider.requiresApiKey || hasKey(provider),
            runsHere = provider.localModelId == null || runsHere(provider),
            needsServer = provider.localModelId == null,
            photoLimit = AIProvider.requestImageLimit(provider, choice.model)
        )
    }

    companion object {
        private val primaryProvider = stringPreferencesKey("selectedAIProvider")
        private val primaryModel = stringPreferencesKey("selectedAIModel")
        private val lastCustomModelKey = stringPreferencesKey("lastPrimaryCustomAIModel")
        private val separateText = booleanPreferencesKey("separateTextProviderEnabled")
        private val textProvider = stringPreferencesKey("selectedTextAIProvider")
        private val textModel = stringPreferencesKey("selectedTextAIModel")
        private fun serverKey(provider: AIProvider) = stringPreferencesKey("customBaseURL_" + provider.name)
        private fun listKey(group: AiModelGroup) = stringPreferencesKey(group.backupsKey)

        // The single backups of older versions. They are only read, until a list is saved.
        private val oldTextOn = booleanPreferencesKey("textAIFallbackEnabled")
        private fun oldOn(group: AiModelGroup) =
            if (group == AiModelGroup.PHOTOS) booleanPreferencesKey("aiFallbackEnabled") else oldTextOn
        private fun oldProvider(group: AiModelGroup) = stringPreferencesKey(
            if (group == AiModelGroup.PHOTOS) "selectedFallbackAIProvider" else "selectedTextFallbackAIProvider"
        )
        private fun oldModel(group: AiModelGroup) = stringPreferencesKey(
            if (group == AiModelGroup.PHOTOS) "selectedFallbackAIModel" else "selectedTextFallbackAIModel"
        )
        private fun oldServer(provider: AIProvider) = stringPreferencesKey("fallbackCustomBaseURL_" + provider.name)
        private val oldServerVersion = intPreferencesKey("fallbackBaseURLMigrationVersion")

        /** The model of an entry as its provider names it now, or null for an unknown provider. */
        fun choice(group: AiModelGroup, backup: AiBackup): ModelChoice? =
            backup.knownProvider?.let { ModelChoice(it, group.supportedModel(it, backup.model.ifEmpty { null })) }

        /** The server an entry really uses. */
        private val AiBackup.address: String get() = server.ifEmpty { knownProvider?.baseUrl.orEmpty() }

        fun read(prefs: Preferences, isExecutable: (LocalModelId) -> Boolean): AiModelSettings {
            fun primary(group: AiModelGroup, provider: Preferences.Key<String>, model: Preferences.Key<String>): ModelChoice {
                val saved = group.providers.firstOrNull { it.name == prefs[provider] }
                val used = executableAIProviderOrDefault(saved, isExecutable)
                return ModelChoice(used, group.supportedModel(used, prefs[model].takeIf { saved == null || saved == used }))
            }
            val photos = primary(AiModelGroup.PHOTOS, primaryProvider, primaryModel)
            return AiModelSettings(
                photos = photos,
                text = if (prefs[separateText] == true) primary(AiModelGroup.TEXT, textProvider, textModel) else photos,
                textUsesPhotoModels = textUsesPhotoModels(prefs),
                backups = AiModelGroup.entries.associateWith { savedBackups(prefs, it) },
                servers = AIProvider.entries.mapNotNull { provider ->
                    prefs[serverKey(provider)]?.takeIf { it.isNotEmpty() }?.let { provider to it }
                }.toMap(),
                lastCustomModel = prefs[lastCustomModelKey].orEmpty()
            )
        }

        fun textUsesPhotoModels(prefs: Preferences): Boolean = when {
            prefs[separateText] == true -> false
            // Someone who had only a text backup keeps it, until it is moved to a list too.
            else -> prefs[listKey(AiModelGroup.TEXT)] != null || prefs[oldTextOn] != true
        }

        /**
         * The saved list. Until there is one, it is the single backup of older versions, also after
         * restoring an old backup from Google Drive, so reading never has to write anything.
         */
        fun savedBackups(prefs: Preferences, group: AiModelGroup): List<AiBackup> {
            AiBackupList.decode(prefs[listKey(group)])?.let { return it }
            val provider = group.providers.firstOrNull { it.name == prefs[oldProvider(group)] }
            val used = provider ?: AIProvider.GEMINI
            // The oldest versions had one address for the primary and the backup.
            val isShared = (prefs[oldServerVersion] ?: 0) < 1
            return AiBackupList.moved(
                on = prefs[oldOn(group)] == true, provider = provider?.name,
                model = prefs[oldModel(group)].takeIf { provider != null },
                server = prefs[oldServer(used)], sharedServer = prefs[serverKey(used)].takeIf { isShared }
            )
        }

        fun saveBackups(prefs: MutablePreferences, group: AiModelGroup, list: List<AiBackup>) {
            prefs[listKey(group)] = AiBackupList.encode(list)
        }

        /** Saves what Settings shows, keeping the entries of providers this version doesn't know. */
        fun saveShownBackups(prefs: MutablePreferences, group: AiModelGroup, shown: List<AiBackup>) = saveBackups(
            prefs, group, AiBackupList.replacingShown(savedBackups(prefs, group), shown) { it.knownProvider == null }
        )

        /** Changes or removes entries of the saved lists. A list that was never saved stays that way. */
        fun changeBackups(prefs: MutablePreferences, change: (AiModelGroup, AIProvider, AiBackup) -> AiBackup?) {
            for (group in AiModelGroup.entries) {
                val saved = AiBackupList.decode(prefs[listKey(group)]) ?: continue
                val cleaned = AiBackupList.cleaned(saved) { backup ->
                    val provider = backup.knownProvider
                    if (provider == null) backup else change(group, provider, backup)
                }
                if (cleaned != saved) saveBackups(prefs, group, cleaned)
            }
        }

        fun savePrimary(prefs: MutablePreferences, group: AiModelGroup, choice: ModelChoice, server: String) {
            val photos = group == AiModelGroup.PHOTOS
            if (photos && prefs[primaryProvider] == AIProvider.CUSTOM_OPENAI.name) {
                prefs[primaryModel]?.let { prefs[lastCustomModelKey] = it }
            }
            if (choice.provider.usesConfigurableRequestTimeout) prefs[serverKey(choice.provider)] = server
            prefs[if (photos) primaryProvider else textProvider] = choice.provider.name
            prefs[if (photos) primaryModel else textModel] = choice.model
        }

        /**
         * Gives Text & Chat its own setup or goes back to the photo one. The first time it starts as
         * a copy of the photo setup; later the text setup chosen before comes back.
         */
        fun setTextUsesPhotoModels(prefs: MutablePreferences, same: Boolean) {
            if (!same && prefs[listKey(AiModelGroup.TEXT)] == null) {
                copyPhotoPrimaryToText(prefs)
                saveBackups(prefs, AiModelGroup.TEXT, savedBackups(prefs, AiModelGroup.PHOTOS).filter { backup ->
                    backup.knownProvider.let { it == null || it in AiModelGroup.TEXT.providers }
                })
            }
            prefs[separateText] = !same
        }

        private fun copyPhotoPrimaryToText(prefs: MutablePreferences) {
            val provider = AIProvider.entries.firstOrNull { it.name == prefs[primaryProvider] } ?: AIProvider.GEMINI
            prefs[textProvider] = provider.name
            prefs[textModel] = provider.supportedModelOrDefault(prefs[primaryModel])
        }

        /**
         * Runs at launch and after a restore: saves the single backups of older versions as lists,
         * then drops entries whose provider isn't offered any more or whose model isn't on this phone.
         */
        fun moveBackupsToLists(prefs: MutablePreferences, isExecutable: (LocalModelId) -> Boolean) {
            if (prefs[listKey(AiModelGroup.PHOTOS)] == null) {
                saveBackups(prefs, AiModelGroup.PHOTOS, savedBackups(prefs, AiModelGroup.PHOTOS))
            }
            if (prefs[listKey(AiModelGroup.TEXT)] == null && !textUsesPhotoModels(prefs)) {
                val backups = savedBackups(prefs, AiModelGroup.TEXT)
                if (prefs[separateText] != true) copyPhotoPrimaryToText(prefs)
                saveBackups(prefs, AiModelGroup.TEXT, backups)
                prefs[separateText] = true
            }
            changeBackups(prefs) { group, provider, backup ->
                backup.takeIf { provider in group.providers && provider.localModelId?.let(isExecutable) != false }
            }
        }
    }
}
