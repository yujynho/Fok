package com.example.data.util

import androidx.compose.runtime.Immutable
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.SettingsEntity
import com.example.data.local.entity.StudioEntity
import com.example.data.local.entity.resolveCatalogDisplayName
import com.example.network.CustomPornhubCatalogue
import com.example.network.CustomXhamsterCatalogue
import com.example.network.SexMexScraper
import com.example.network.StashScene
import java.util.Locale

@Immutable
data class HeroCatalogOption(
    val id: String,
    val displayTitle: String,
    val subtitle: String,
    val badge: String
)

@Immutable
data class HeroSlideItem(
    val scene: StashScene,
    val catalogId: String,
    val catalogTitle: String
)

/**
 * Pure domain rules for Home Hero Mode: minimum catalogue threshold,
 * catalogue enumeration/sanitization, deletion pruning, and round-robin
 * interleaving of trending scenes across selected catalogues.
 */
object HeroModePolicy {
    const val MIN_CATALOGUES = 3
    const val MAX_SCENES_PER_CATALOGUE = 5
    const val MAX_TOTAL_HERO_SCENES = 18
    const val AUTO_SCROLL_INTERVAL_MS = 4800L

    const val CATALOG_STASHDB_TRENDING = "STASHDB_TRENDING"
    const val CATALOG_JAVSTASH_TRENDING = "JAVSTASH_TRENDING"
    const val CATALOG_SEXMEX_LATEST = "SEXMEX_LATEST"
    const val ACTOR_CATALOG_PREFIX = "ACTOR:"
    const val STUDIO_CATALOG_PREFIX = "STUDIO:"

    fun buildAvailableCatalogOptions(
        allActors: List<ActorEntity>,
        allStudios: List<StudioEntity>,
        customPornhubCatalogues: List<CustomPornhubCatalogue>,
        customXhamsterCatalogues: List<CustomXhamsterCatalogue>,
        deletedCatalogIds: Set<String>,
        catalogOrder: List<String>,
        customCatalogNames: Map<String, String>
    ): List<HeroCatalogOption> {
        val list = ArrayList<HeroCatalogOption>(
            3 + customPornhubCatalogues.size + customXhamsterCatalogues.size + allActors.size + allStudios.size
        )

        if (CATALOG_STASHDB_TRENDING !in deletedCatalogIds) {
            list.add(
                HeroCatalogOption(
                    id = CATALOG_STASHDB_TRENDING,
                    displayTitle = resolveCatalogDisplayName(CATALOG_STASHDB_TRENDING, "StashDB", customCatalogNames),
                    subtitle = "StashDB  |  Trending",
                    badge = "Built-in"
                )
            )
        }
        if (CATALOG_JAVSTASH_TRENDING !in deletedCatalogIds) {
            list.add(
                HeroCatalogOption(
                    id = CATALOG_JAVSTASH_TRENDING,
                    displayTitle = resolveCatalogDisplayName(CATALOG_JAVSTASH_TRENDING, "JAVStash", customCatalogNames),
                    subtitle = "JAVStash.org  |  Trending",
                    badge = "Built-in"
                )
            )
        }
        if (CATALOG_SEXMEX_LATEST !in deletedCatalogIds) {
            list.add(
                HeroCatalogOption(
                    id = CATALOG_SEXMEX_LATEST,
                    displayTitle = resolveCatalogDisplayName(CATALOG_SEXMEX_LATEST, "SexMex", customCatalogNames),
                    subtitle = "SexMex  |  Studio",
                    badge = "Built-in"
                )
            )
        }

        for (phCat in customPornhubCatalogues) {
            if (phCat.id in deletedCatalogIds) continue
            list.add(
                HeroCatalogOption(
                    id = phCat.id,
                    displayTitle = resolveCatalogDisplayName(phCat.id, phCat.modelName, customCatalogNames),
                    subtitle = "PornHub  |  Most Viewed",
                    badge = "PornHub"
                )
            )
        }

        for (xhCat in customXhamsterCatalogues) {
            if (xhCat.id in deletedCatalogIds) continue
            list.add(
                HeroCatalogOption(
                    id = xhCat.id,
                    displayTitle = resolveCatalogDisplayName(xhCat.id, xhCat.modelName, customCatalogNames),
                    subtitle = "xHamster  |  Trending",
                    badge = "xHamster"
                )
            )
        }

        for (actor in allActors) {
            val catId = "$ACTOR_CATALOG_PREFIX${actor.name}"
            if (catId in deletedCatalogIds) continue
            val isSexMexActor = SexMexScraper.isSexMexActorId(actor.stashDbId)
            val cleanActorName = if (isSexMexActor) {
                SexMexScraper.stripSexMexCatalogSuffix(actor.name)
            } else {
                actor.name
            }
            val sourceLabel = when {
                isSexMexActor -> "SexMex  |  Performer"
                actor.isJavStash -> "JAVStash.org  |  Performer"
                else -> "StashDB  |  Performer"
            }
            list.add(
                HeroCatalogOption(
                    id = catId,
                    displayTitle = resolveCatalogDisplayName(catId, cleanActorName, customCatalogNames),
                    subtitle = sourceLabel,
                    badge = if (isSexMexActor) "SexMex" else "Actor"
                )
            )
        }

        for (studio in allStudios) {
            val catId = "$STUDIO_CATALOG_PREFIX${studio.name}"
            if (catId in deletedCatalogIds) continue
            val sourceLabel = if (studio.isJavStash) "JAVStash.org  |  Studio" else "StashDB  |  Studio"
            list.add(
                HeroCatalogOption(
                    id = catId,
                    displayTitle = resolveCatalogDisplayName(catId, studio.name, customCatalogNames),
                    subtitle = sourceLabel,
                    badge = "Studio"
                )
            )
        }

        if (catalogOrder.isEmpty()) return list
        val orderMap = HashMap<String, Int>(catalogOrder.size)
        catalogOrder.forEachIndexed { index, id -> orderMap.putIfAbsent(id, index) }
        return list.sortedWith(compareBy { orderMap[it.id] ?: Int.MAX_VALUE })
    }

    fun sanitizeSelectedCatalogIds(
        selectedIds: List<String>,
        validAvailableIds: Set<String>
    ): List<String> {
        if (selectedIds.isEmpty() || validAvailableIds.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>(selectedIds.size)
        for (raw in selectedIds) {
            val clean = raw.trim()
            if (clean.isNotEmpty() && clean in validAvailableIds) {
                seen.add(clean)
            }
        }
        return seen.toList()
    }

    fun isHeroReadyToDisplay(
        enabled: Boolean,
        selectedIds: List<String>,
        validAvailableIds: Set<String>? = null
    ): Boolean {
        if (!enabled) return false
        val effectiveCount = if (validAvailableIds == null) {
            selectedIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().count()
        } else {
            sanitizeSelectedCatalogIds(selectedIds, validAvailableIds).size
        }
        return effectiveCount >= MIN_CATALOGUES
    }

    fun removeDeletedCatalogFromHero(
        currentSettings: SettingsEntity,
        removedCatalogId: String
    ): SettingsEntity {
        val cleanTarget = removedCatalogId.trim()
        if (cleanTarget.isEmpty() || currentSettings.heroCatalogIds.isEmpty()) return currentSettings
        val remaining = currentSettings.heroCatalogIds.filterNot {
            it.equals(cleanTarget, ignoreCase = true)
        }
        if (remaining.size == currentSettings.heroCatalogIds.size) return currentSettings
        val nextEnabled = currentSettings.heroModeEnabled && remaining.size >= MIN_CATALOGUES
        return currentSettings.copy(
            heroCatalogIds = remaining,
            heroModeEnabled = nextEnabled
        )
    }

    fun interleaveTrendingSlides(
        selectedCatalogIds: List<String>,
        scenesByCatalog: Map<String, List<StashScene>>,
        catalogTitles: Map<String, String> = emptyMap(),
        maxPerCatalog: Int = MAX_SCENES_PER_CATALOGUE,
        maxTotal: Int = MAX_TOTAL_HERO_SCENES
    ): List<HeroSlideItem> {
        if (selectedCatalogIds.isEmpty() || scenesByCatalog.isEmpty() || maxPerCatalog <= 0 || maxTotal <= 0) {
            return emptyList()
        }
        val cleanCatalogIds = selectedCatalogIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (cleanCatalogIds.isEmpty()) return emptyList()

        val eligibleQueues = LinkedHashMap<String, List<StashScene>>(cleanCatalogIds.size)
        for (catId in cleanCatalogIds) {
            val scenes = scenesByCatalog[catId].orEmpty()
            val withArtwork = scenes.filter { hasUsableCover(it) }
            if (withArtwork.isNotEmpty()) {
                eligibleQueues[catId] = withArtwork
            }
        }
        if (eligibleQueues.isEmpty()) return emptyList()

        val result = ArrayList<HeroSlideItem>(minOf(maxTotal, eligibleQueues.size * maxPerCatalog))
        val seenSceneIds = HashSet<String>(maxTotal * 2)
        val cursors = HashMap<String, Int>(eligibleQueues.size)
        val countsPerCatalog = HashMap<String, Int>(eligibleQueues.size)

        var addedInPass = true
        while (addedInPass && result.size < maxTotal) {
            addedInPass = false
            for ((catId, queue) in eligibleQueues) {
                if (result.size >= maxTotal) break
                val taken = countsPerCatalog[catId] ?: 0
                if (taken >= maxPerCatalog) continue
                var idx = cursors[catId] ?: 0
                while (idx < queue.size) {
                    val candidate = queue[idx++]
                    val sceneKey = candidate.id.trim().lowercase(Locale.US)
                    if (sceneKey.isNotEmpty() && seenSceneIds.add(sceneKey)) {
                        result.add(
                            HeroSlideItem(
                                scene = candidate,
                                catalogId = catId,
                                catalogTitle = catalogTitles[catId].orEmpty()
                            )
                        )
                        countsPerCatalog[catId] = taken + 1
                        addedInPass = true
                        break
                    }
                }
                cursors[catId] = idx
            }
        }
        return result
    }

    private fun hasUsableCover(scene: StashScene): Boolean {
        return !scene.coverUrl.isNullOrBlank() || !scene.fallbackCoverUrl.isNullOrBlank()
    }
}
