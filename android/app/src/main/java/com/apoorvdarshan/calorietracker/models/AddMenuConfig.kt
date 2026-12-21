package com.apoorvdarshan.calorietracker.models

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AddMenuGroupConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val methods: List<String>
)

@Serializable
data class AddMenuConfig(
    val version: Int = CURRENT_VERSION,
    val groups: List<AddMenuGroupConfig> = emptyList(),
    /** Standalone methods shown directly under +, after the groups. With no groups this is the whole menu. */
    val flatMethods: List<String> = emptyList()
) {
    val usesFlatLayout: Boolean get() = groups.isEmpty()

    /**
     * Normalizes the menu for saving. [forEditor] keeps what the settings editor is still
     * working on — empty groups and group names as typed — so adding a group or typing a
     * space is not undone mid-edit.
     */
    fun sanitized(forEditor: Boolean = false): AddMenuConfig {
        val seen = mutableSetOf<FoodLogMethod>()

        fun filterMethods(raw: List<String>): List<String> {
            val result = mutableListOf<String>()
            for (key in raw) {
                val method = FoodLogMethod.fromStorage(key) ?: continue
                if (method !in seen) {
                    seen += method
                    result += method.storageKey
                }
            }
            return result
        }

        val trimmedGroups = groups.take(3).mapNotNull { group ->
            val methods = filterMethods(group.methods).let { keys ->
                if (version < 3 && group.name == DEFAULT_GROUP_PHOTO_SCAN &&
                    keys == listOf("camera", "photos", "barcode")
                ) keys.dropLast(1) else keys
            }
            if (methods.isEmpty() && !forEditor) return@mapNotNull null
            AddMenuGroupConfig(
                id = group.id.ifBlank { UUID.randomUUID().toString() },
                name = when {
                    group.name.isBlank() -> DEFAULT_GROUP_FALLBACK_NAME
                    forEditor -> group.name
                    else -> group.name.trim()
                },
                methods = methods
            )
        }

        // Version 1 only showed the flat list when there were no groups.
        val ignoresFlatMethods = version < 2 && trimmedGroups.any { it.methods.isNotEmpty() }
        return copy(
            version = CURRENT_VERSION,
            groups = trimmedGroups,
            flatMethods = if (ignoresFlatMethods) emptyList() else filterMethods(flatMethods)
        )
    }

    /** Every method on the menu, groups first, then the standalone methods. */
    fun visibleMethods(): List<FoodLogMethod> =
        resolvedGroups().flatMap { it.methods } + resolvedFlatMethods()

    fun resolvedGroups(): List<ResolvedAddMenuGroup> =
        groups.mapNotNull { group ->
            val methods = group.methods.mapNotNull(FoodLogMethod::fromStorage)
            if (methods.isEmpty()) return@mapNotNull null
            ResolvedAddMenuGroup(
                id = group.id,
                name = group.name,
                methods = methods
            )
        }

    fun resolvedFlatMethods(): List<FoodLogMethod> =
        flatMethods.mapNotNull(FoodLogMethod::fromStorage)

    /**
     * Puts a hidden method back on the menu, for the settings editor (empty groups stay).
     *
     * - [standalone]: append to [flatMethods], directly under +.
     * - [groupIndex] set: add to that group (and drop the key from every other group).
     * - Flat layout: append to [flatMethods].
     * - Grouped layout with no index: last group, or the first group that already
     *   has methods if the last one is empty.
     */
    fun withRestoredMethod(
        method: FoodLogMethod,
        groupIndex: Int? = null,
        standalone: Boolean = false
    ): AddMenuConfig {
        val key = method.storageKey
        val targetIndex = when {
            standalone -> null
            groupIndex != null && groupIndex in groups.indices -> groupIndex
            usesFlatLayout -> null
            groups.last().methods.isNotEmpty() -> groups.lastIndex
            else -> groups.indexOfFirst { it.methods.isNotEmpty() }.takeIf { it >= 0 }
                ?: groups.lastIndex
        }
        val nextGroups = groups.mapIndexed { idx, group ->
            val others = group.methods.filterNot { it == key }
            if (idx == targetIndex) group.copy(methods = others + key) else group.copy(methods = others)
        }
        val otherStandalone = flatMethods.filterNot { it == key }
        return copy(
            groups = nextGroups,
            flatMethods = if (targetIndex == null) otherStandalone + key else otherStandalone
        ).sanitized(forEditor = true)
    }

    companion object {
        /** Version 3 folds the default Barcode row into Camera. Explicit shortcuts remain available. */
        const val CURRENT_VERSION = 3
        const val STORAGE_KEY = "addMenu.config"

        /** Stable identifiers for default group names — resolved to localized strings at display time. */
        const val DEFAULT_GROUP_PHOTO_SCAN = "__default_photo_scan__"
        const val DEFAULT_GROUP_DESCRIBE_MEAL = "__default_describe_meal__"
        const val DEFAULT_GROUP_REUSE_MEAL = "__default_reuse_meal__"
        const val DEFAULT_GROUP_FALLBACK_NAME = "__default_group__"

        /** The food camera handles both photos and barcodes. */
        val Default = AddMenuConfig(
            groups = listOf(
                AddMenuGroupConfig(
                    name = DEFAULT_GROUP_PHOTO_SCAN,
                    methods = listOf(
                        FoodLogMethod.CAMERA.storageKey,
                        FoodLogMethod.PHOTOS.storageKey
                    )
                ),
                AddMenuGroupConfig(
                    name = DEFAULT_GROUP_DESCRIBE_MEAL,
                    methods = listOf(
                        FoodLogMethod.TEXT.storageKey,
                        FoodLogMethod.VOICE.storageKey,
                        FoodLogMethod.MANUAL.storageKey
                    )
                ),
                AddMenuGroupConfig(
                    name = DEFAULT_GROUP_REUSE_MEAL,
                    methods = listOf(
                        FoodLogMethod.RECENT.storageKey,
                        FoodLogMethod.FREQUENT.storageKey,
                        FoodLogMethod.FAVORITES.storageKey,
                        FoodLogMethod.COPY_FROM_DAY.storageKey
                    )
                )
            )
        )

        fun decode(raw: String?): AddMenuConfig {
            if (raw.isNullOrBlank()) return Default
            return runCatching {
                val decoded = json.decodeFromString<AddMenuConfig>(raw)
                val sanitized = decoded.sanitized()
                if (sanitized.groups.isEmpty() && sanitized.flatMethods.isEmpty()) {
                    val hadConfiguredContent = decoded.groups.any { it.methods.isNotEmpty() } ||
                        decoded.flatMethods.isNotEmpty()
                    if (hadConfiguredContent) Default else sanitized
                } else {
                    sanitized
                }
            }.getOrDefault(Default)
        }

        fun encode(config: AddMenuConfig): String =
            json.encodeToString(serializer(), config.sanitized())

        /**
         * Settings startup reads the menu, then later replaces the whole screen state.
         * If the user already edited during that gap, keep the menu on screen.
         */
        fun afterSettingsSnapshot(
            alreadyLoaded: Boolean,
            onScreen: AddMenuConfig,
            diskRead: AddMenuConfig,
        ): AddMenuConfig = if (alreadyLoaded) onScreen else diskRead

        private val json = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}

data class ResolvedAddMenuGroup(
    val id: String,
    val name: String,
    val methods: List<FoodLogMethod>
)

internal fun defaultGroupNameRes(storedName: String): Int? = when (storedName) {
    AddMenuConfig.DEFAULT_GROUP_PHOTO_SCAN -> R.string.home_menu_photo_scan
    AddMenuConfig.DEFAULT_GROUP_DESCRIBE_MEAL -> R.string.home_menu_describe_meal
    AddMenuConfig.DEFAULT_GROUP_REUSE_MEAL -> R.string.home_menu_reuse_meal
    AddMenuConfig.DEFAULT_GROUP_FALLBACK_NAME -> R.string.settings_add_menu_new_group
    else -> null
}

@Composable
fun AddMenuGroupConfig.displayName(): String {
    defaultGroupNameRes(name)?.let { return stringResource(it) }
    return name
}

@Composable
fun ResolvedAddMenuGroup.displayName(): String {
    defaultGroupNameRes(name)?.let { return stringResource(it) }
    return name
}
