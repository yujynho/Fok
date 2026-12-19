package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.entity.HeroDisplayStyle
import com.example.data.local.entity.SettingsEntity
import com.example.data.local.entity.parseCustomCatalogNames
import com.example.data.util.HeroModePolicy
import com.example.ui.MainViewModel
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

private const val HERO_SEARCH_FILTER_THRESHOLD = 8

@Composable
fun SettingsHeroModePage(
    viewModel: MainViewModel,
    currentSettings: SettingsEntity,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settingsColors = rememberSettingsColors()
    val accent = LocalAccentColor.current

    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val customPornhubCatalogues by viewModel.customPornhubCatalogues.collectAsStateWithLifecycle()
    val customXhamsterCatalogues by viewModel.customXhamsterCatalogues.collectAsStateWithLifecycle()
    val deletedCatalogIds by viewModel.deletedCatalogIds.collectAsStateWithLifecycle()

    val customCatalogNames = remember(currentSettings.customCatalogNamesJson) {
        parseCustomCatalogNames(currentSettings.customCatalogNamesJson)
    }

    val availableCatalogs = remember(
        allActors,
        allStudios,
        customPornhubCatalogues,
        customXhamsterCatalogues,
        deletedCatalogIds,
        currentSettings.catalogOrder,
        customCatalogNames
    ) {
        HeroModePolicy.buildAvailableCatalogOptions(
            allActors = allActors,
            allStudios = allStudios,
            customPornhubCatalogues = customPornhubCatalogues,
            customXhamsterCatalogues = customXhamsterCatalogues,
            deletedCatalogIds = deletedCatalogIds,
            catalogOrder = currentSettings.catalogOrder,
            customCatalogNames = customCatalogNames
        )
    }
    val validAvailableIds = remember(availableCatalogs) {
        availableCatalogs.mapTo(HashSet(availableCatalogs.size)) { it.id }
    }
    val selectedIds = remember(currentSettings.heroCatalogIds, validAvailableIds) {
        HeroModePolicy.sanitizeSelectedCatalogIds(currentSettings.heroCatalogIds, validAvailableIds)
    }
    val selectedSet = remember(selectedIds) { selectedIds.toHashSet() }
    val selectedCount = selectedIds.size
    val meetsMinimum = selectedCount >= HeroModePolicy.MIN_CATALOGUES
    val isEnabled = currentSettings.heroModeEnabled && meetsMinimum
    val activeStyle = remember(currentSettings.heroDisplayStyle) {
        HeroDisplayStyle.fromId(currentSettings.heroDisplayStyle)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val filteredCatalogs = remember(availableCatalogs, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            availableCatalogs
        } else {
            availableCatalogs.filter {
                it.displayTitle.contains(q, ignoreCase = true) ||
                    it.subtitle.contains(q, ignoreCase = true) ||
                    it.badge.contains(q, ignoreCase = true)
            }
        }
    }

    val needMinToast = stringResource(R.string.hero_mode_toast_need_min, HeroModePolicy.MIN_CATALOGUES)
    val keepMinToast = stringResource(R.string.hero_mode_toast_keep_min, HeroModePolicy.MIN_CATALOGUES)

    val handleToggleEnabled: (Boolean) -> Unit = { targetEnabled ->
        if (targetEnabled && !meetsMinimum) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            Toast.makeText(context, needMinToast, Toast.LENGTH_SHORT).show()
        } else {
            val changed = viewModel.setHeroModeEnabled(targetEnabled, validAvailableIds)
            if (targetEnabled && !changed) {
                Toast.makeText(context, needMinToast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val handleToggleCatalog: (String) -> Unit = { catalogId ->
        val updated = viewModel.toggleHeroCatalogSelection(catalogId, validAvailableIds)
        if (!updated) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            Toast.makeText(context, keepMinToast, Toast.LENGTH_SHORT).show()
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val toggleSubtitle = when {
        isEnabled -> stringResource(R.string.hero_mode_toggle_subtitle_on)
        meetsMinimum -> stringResource(R.string.hero_mode_toggle_subtitle_ready)
        else -> stringResource(R.string.hero_mode_toggle_subtitle_need_min, HeroModePolicy.MIN_CATALOGUES)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(SettingsTokens.GroupSpacing)
    ) {
        // 1. Master Hero Mode Toggle
        Column {
            GroupedCard {
                SettingsRow(
                    title = stringResource(R.string.hero_mode_title),
                    subtitle = toggleSubtitle,
                    iconRole = AppIconRole.CAROUSEL,
                    trailing = {
                        AppSwitch(
                            checked = isEnabled,
                            onCheckedChange = handleToggleEnabled,
                            modifier = Modifier.testTag("hero_mode_enable_switch")
                        )
                    },
                    onClick = { handleToggleEnabled(!isEnabled) },
                    modifier = Modifier.testTag("hero_mode_enable_row")
                )
            }
            SettingsFooterCaption(text = stringResource(R.string.hero_mode_footer_caption))
        }

        // 2. Display Style Selector (Kanime Card Stage vs Edge-to-Edge Full Width)
        Column {
            SettingsSectionHeader(text = stringResource(R.string.hero_mode_section_style))
            GroupedCard {
                HeroStylePreviewRow(
                    selectedStyle = activeStyle,
                    onSelectStyle = { style ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setHeroDisplayStyle(style)
                    },
                    settingsColors = settingsColors,
                    accent = accent
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.hero_mode_style_card_title),
                    subtitle = stringResource(R.string.hero_mode_style_card_subtitle),
                    iconRole = AppIconRole.IMAGE,
                    trailing = {
                        SettingsRadioIndicator(
                            selected = activeStyle == HeroDisplayStyle.CARD_STAGE,
                            colors = settingsColors
                        )
                    },
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setHeroDisplayStyle(HeroDisplayStyle.CARD_STAGE)
                    },
                    modifier = Modifier.testTag("hero_style_card_stage_row")
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.hero_mode_style_full_title),
                    subtitle = stringResource(R.string.hero_mode_style_full_subtitle),
                    iconRole = AppIconRole.FULLSCREEN,
                    trailing = {
                        SettingsRadioIndicator(
                            selected = activeStyle == HeroDisplayStyle.FULL_WIDTH,
                            colors = settingsColors
                        )
                    },
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setHeroDisplayStyle(HeroDisplayStyle.FULL_WIDTH)
                    },
                    modifier = Modifier.testTag("hero_style_full_width_row")
                )
            }
        }

        // 3. Catalogue Picker (Minimum 3)
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsSectionHeader(
                    text = stringResource(R.string.hero_mode_section_catalogues),
                    modifier = Modifier.weight(1f)
                )
                val badgeBg by animateColorAsState(
                    targetValue = if (meetsMinimum) {
                        accent.copy(alpha = if (settingsColors.isLight) 0.14f else 0.22f)
                    } else {
                        settingsColors.buttonContainer
                    },
                    animationSpec = AppMotion.DefaultColorSpec,
                    label = "hero_count_badge_bg"
                )
                val badgeTextColor by animateColorAsState(
                    targetValue = if (meetsMinimum) {
                        if (settingsColors.isLight) accent else Color.White
                    } else {
                        settingsColors.textSecondary
                    },
                    animationSpec = AppMotion.DefaultColorSpec,
                    label = "hero_count_badge_text"
                )
                val countLabel = if (meetsMinimum) {
                    stringResource(R.string.hero_mode_count_selected, selectedCount)
                } else {
                    stringResource(
                        R.string.hero_mode_count_min_progress,
                        selectedCount,
                        HeroModePolicy.MIN_CATALOGUES
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp, bottom = 6.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("hero_mode_selected_count_badge")
                ) {
                    Text(
                        text = countLabel,
                        color = badgeTextColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            if (availableCatalogs.size > HERO_SEARCH_FILTER_THRESHOLD) {
                SettingsCapsuleTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = stringResource(R.string.hero_mode_search_placeholder),
                    colors = settingsColors,
                    leadingIcon = {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = null,
                            tint = settingsColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { searchQuery = "" }
                                    .testTag("hero_mode_search_clear_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                    contentDescription = stringResource(R.string.hero_mode_clear_search),
                                    tint = settingsColors.textSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("hero_mode_search_input")
                )
            }

            if (availableCatalogs.size < HeroModePolicy.MIN_CATALOGUES) {
                GroupedCard(
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = SettingsTokens.RowHorizontalPadding,
                                vertical = SettingsTokens.RowVerticalPadding
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.WARNING),
                            contentDescription = null,
                            tint = settingsColors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.hero_mode_not_enough_catalogues,
                                HeroModePolicy.MIN_CATALOGUES
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp
                            ),
                            color = settingsColors.textSecondary
                        )
                    }
                }
            }

            if (filteredCatalogs.isNotEmpty()) {
                GroupedCard {
                    filteredCatalogs.forEachIndexed { index, option ->
                        val isSelected = option.id in selectedSet
                        SettingsRow(
                            title = option.displayTitle,
                            subtitle = option.subtitle,
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(settingsColors.buttonContainer)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = option.badge,
                                            color = settingsColors.textSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                    SettingsRadioIndicator(
                                        selected = isSelected,
                                        colors = settingsColors
                                    )
                                }
                            },
                            onClick = { handleToggleCatalog(option.id) },
                            modifier = Modifier.testTag("hero_catalog_row_${option.id}")
                        )
                        if (index < filteredCatalogs.lastIndex) {
                            SettingsDivider()
                        }
                    }
                }
            } else if (searchQuery.isNotBlank()) {
                GroupedCard {
                    Text(
                        text = stringResource(R.string.hero_mode_empty_filtered, searchQuery.trim()),
                        color = settingsColors.textSecondary,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = SettingsTokens.RowHorizontalPadding,
                                vertical = 20.dp
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStylePreviewRow(
    selectedStyle: HeroDisplayStyle,
    onSelectStyle: (HeroDisplayStyle) -> Unit,
    settingsColors: SettingsColors,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroStyleSchematicTile(
            label = stringResource(R.string.hero_mode_style_card_title),
            isFullWidth = false,
            selected = selectedStyle == HeroDisplayStyle.CARD_STAGE,
            settingsColors = settingsColors,
            accent = accent,
            onClick = { onSelectStyle(HeroDisplayStyle.CARD_STAGE) },
            modifier = Modifier
                .weight(1f)
                .testTag("hero_style_preview_card")
        )
        HeroStyleSchematicTile(
            label = stringResource(R.string.hero_mode_style_full_title),
            isFullWidth = true,
            selected = selectedStyle == HeroDisplayStyle.FULL_WIDTH,
            settingsColors = settingsColors,
            accent = accent,
            onClick = { onSelectStyle(HeroDisplayStyle.FULL_WIDTH) },
            modifier = Modifier
                .weight(1f)
                .testTag("hero_style_preview_full")
        )
    }
}

@Composable
private fun HeroStyleSchematicTile(
    label: String,
    isFullWidth: Boolean,
    selected: Boolean,
    settingsColors: SettingsColors,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent else settingsColors.divider,
        animationSpec = AppMotion.DefaultColorSpec,
        label = "hero_preview_border"
    )
    val frameShape = RoundedCornerShape(14.dp)
    val bannerBg = if (settingsColors.isLight) Color(0xFF2B2D31) else Color(0xFF34363B)

    Column(
        modifier = modifier
            .clip(frameShape)
            .background(settingsColors.fieldContainer)
            .border(width = if (selected) 1.8.dp else 0.9.dp, color = borderColor, shape = frameShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Mini Home screen mockup strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(28.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(settingsColors.textSecondary.copy(alpha = 0.4f))
            )
            Spacer(modifier = Modifier.height(if (isFullWidth) 5.dp else 6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isFullWidth) 0.dp else 8.dp)
                    .aspectRatio(16f / 9f)
                    .clip(if (isFullWidth) RectangleShape else RoundedCornerShape(9.dp))
                    .background(bannerBg)
            ) {
                // Bottom-left schematic logo + Go details pill
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 7.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.9f))
                    )
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(7.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
                // Bottom-right schematic dots
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(7.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Box(
                        modifier = Modifier
                            .size(2.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.5f))
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            // Mini placeholder row representing first catalogue underneath
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(settingsColors.textSecondary.copy(alpha = 0.28f))
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            color = if (selected) settingsColors.textPrimary else settingsColors.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
