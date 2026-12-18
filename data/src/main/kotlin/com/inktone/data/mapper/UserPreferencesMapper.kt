package com.inktone.data.mapper

import com.inktone.domain.model.AccessibilityPresetBackup
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AppTheme
import com.inktone.domain.model.DarkModePresetBackup
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.ReaderOrientation
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.toHex
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.infrastructure.database.entity.UserPreferencesEntity

fun UserPreferences.toEntity(): UserPreferencesEntity = UserPreferencesEntity(
    theme = theme, fontSize = fontSize, defaultTtsEngine = defaultTtsEngine.name,
    crashReportingEnabled = crashReportingEnabled,
    fontFamily = fontFamily.name,
    customFontId = customFontId,
    reduceMotion = reduceMotion,
    dynamicColorEnabled = dynamicColorEnabled, readingRulerEnabled = readingRulerEnabled,
    dailyGoalMinutes = dailyGoalMinutes, activeVoiceProfileId = activeVoiceProfileId,
    englishVoiceProfileId = englishVoiceProfileId,
    readingMode = readingMode, audioGain = audioGain, useSystemFontScale = useSystemFontScale,
    lineHeightMultiplier = lineHeightMultiplier, readerBrightness = readerBrightness,
    eyeRestReminderEnabled = eyeRestReminderEnabled,
    eyeRestReminderIntervalMinutes = eyeRestReminderIntervalMinutes,
    appTheme = appTheme.name,
    libraryLayoutMode = libraryLayoutMode,
    hasSeenOnboarding = hasSeenOnboarding,
    hasPromptedVoiceDownload = hasPromptedVoiceDownload,
    hasPromptedEnglishVoiceDownload = hasPromptedEnglishVoiceDownload,
    deviceId = deviceId,
    deviceDisplayName = deviceDisplayName,
    syncProvider = syncProvider,
    syncAccountLabel = syncAccountLabel,
    syncLinkedAt = syncLinkedAt,
    syncLastSyncAt = syncLastSyncAt,
    syncLastAutoSyncFailed = syncLastAutoSyncFailed,
    syncLastFailureReason = syncLastFailureReason,
    syncAutoEnabled = syncAutoEnabled,
    syncWifiOnly = syncWifiOnly,
    readerMarginStep = readerMarginStep,
    paragraphSpacingStep = paragraphSpacingStep,
    textJustified = textJustified,
    keepScreenOn = keepScreenOn,
    autoScrollSpeed = autoScrollSpeed,
    recentAnnotationColors = recentAnnotationColors.joinToString(",") { it.toHex() },
    darkModePresetBackup = darkModePresetBackup?.encode(),
    accessibilityPresetBackup = accessibilityPresetBackup?.encode(),
    volumeKeysTurnPages = volumeKeysTurnPages,
    pageTapZones = pageTapZones.name,
    brightnessSwipeEnabled = brightnessSwipeEnabled,
    readerOrientation = readerOrientation.name,
    statusLineShowsBattery = statusLineShowsBattery,
    onlineMetadataEnabled = onlineMetadataEnabled,
    statusLineShowsClock = statusLineShowsClock,
    dictionaryApps = encodeDictionaryApps(dictionaryApps),
    assistantApp = assistantApp,
    letterSpacingEm = letterSpacingEm,
    fontWeightStep = fontWeightStep,
    readingThemeFollowsSystem = readingThemeFollowsSystem,
    darkReadingTheme = darkReadingTheme,
)

fun UserPreferencesEntity.toDomain(): UserPreferences = UserPreferences(
    // Lot 9 — id de thème (String), plus un enum : la migration 18→19
    // garantit qu'une base réécrite ne contient plus les anciens noms
    // d'enum (LIGHT/DARK/SEPIA/SYSTEM), aucun lookup/valueOf ici.
    theme = theme, fontSize = fontSize,
    defaultTtsEngine = TtsEngineId.valueOf(defaultTtsEngine),
    crashReportingEnabled = crashReportingEnabled,
    fontFamily = FontFamily.valueOf(fontFamily),
    customFontId = customFontId?.takeIf { it.isNotBlank() },
    reduceMotion = reduceMotion,
    dynamicColorEnabled = dynamicColorEnabled, readingRulerEnabled = readingRulerEnabled,
    dailyGoalMinutes = dailyGoalMinutes, activeVoiceProfileId = activeVoiceProfileId,
    englishVoiceProfileId = englishVoiceProfileId,
    readingMode = readingMode, audioGain = audioGain, useSystemFontScale = useSystemFontScale,
    lineHeightMultiplier = lineHeightMultiplier, readerBrightness = readerBrightness,
    eyeRestReminderEnabled = eyeRestReminderEnabled,
    eyeRestReminderIntervalMinutes = eyeRestReminderIntervalMinutes,
    appTheme = AppTheme.valueOf(appTheme),
    libraryLayoutMode = libraryLayoutMode,
    hasSeenOnboarding = hasSeenOnboarding,
    hasPromptedVoiceDownload = hasPromptedVoiceDownload,
    hasPromptedEnglishVoiceDownload = hasPromptedEnglishVoiceDownload,
    deviceId = deviceId,
    deviceDisplayName = deviceDisplayName,
    syncProvider = syncProvider,
    syncAccountLabel = syncAccountLabel,
    syncLinkedAt = syncLinkedAt,
    syncLastSyncAt = syncLastSyncAt,
    syncLastAutoSyncFailed = syncLastAutoSyncFailed,
    syncLastFailureReason = syncLastFailureReason,
    syncAutoEnabled = syncAutoEnabled,
    syncWifiOnly = syncWifiOnly,
    readerMarginStep = readerMarginStep,
    paragraphSpacingStep = paragraphSpacingStep,
    textJustified = textJustified,
    keepScreenOn = keepScreenOn,
    autoScrollSpeed = autoScrollSpeed,
    // Lot 22, tâche 12 / Lot 23 — repli défensif (constat 11 : une valeur
    // illisible, ex. base restaurée depuis une version future, est ignorée
    // plutôt que de faire planter la restauration des préférences).
    recentAnnotationColors = recentAnnotationColors.split(",")
        .mapNotNull { raw -> if (raw.isBlank()) null else runCatching { AnnotationColor.parse(raw) }.getOrNull() },
    darkModePresetBackup = DarkModePresetBackup.decode(darkModePresetBackup),
    accessibilityPresetBackup = AccessibilityPresetBackup.decode(accessibilityPresetBackup),
    volumeKeysTurnPages = volumeKeysTurnPages,
    // Une valeur inconnue (base restaurée depuis une version future) revient aux bords.
    pageTapZones = PageTapZones.entries.firstOrNull { it.name == pageTapZones } ?: PageTapZones.EDGES,
    brightnessSwipeEnabled = brightnessSwipeEnabled,
    readerOrientation = ReaderOrientation.entries.firstOrNull { it.name == readerOrientation } ?: ReaderOrientation.SYSTEM,
    statusLineShowsBattery = statusLineShowsBattery,
    onlineMetadataEnabled = onlineMetadataEnabled,
    statusLineShowsClock = statusLineShowsClock,
    dictionaryApps = decodeDictionaryApps(dictionaryApps),
    assistantApp = assistantApp?.takeIf { it.isNotBlank() },
    letterSpacingEm = letterSpacingEm,
    fontWeightStep = fontWeightStep,
    readingThemeFollowsSystem = readingThemeFollowsSystem,
    darkReadingTheme = darkReadingTheme,
)

// `fr=paquet/classe;en=paquet/classe` : un nom de composant Android ne contient ni `=` ni `;`.
private fun encodeDictionaryApps(apps: Map<ContentLanguage, String>): String =
    apps.entries.sortedBy { it.key.code }.joinToString(";") { (language, component) -> "${language.code}=$component" }

// Une entrée illisible est ignorée, comme les couleurs récentes : jamais d'échec de lecture des préférences.
private fun decodeDictionaryApps(encoded: String): Map<ContentLanguage, String> =
    encoded.split(";").mapNotNull { entry ->
        val language = ContentLanguage.parse(entry.substringBefore('=', ""))
        val component = entry.substringAfter('=', "")
        if (language == null || component.isBlank()) null else language to component
    }.toMap()
