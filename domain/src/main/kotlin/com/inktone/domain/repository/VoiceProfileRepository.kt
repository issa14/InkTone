package com.inktone.domain.repository

import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.model.voiceProfileIdFor
import com.inktone.domain.valueobject.ContentLanguage

interface VoiceProfileRepository {
    suspend fun getById(id: String): VoiceProfile?
    suspend fun getAll(): List<VoiceProfile>
    suspend fun save(profile: VoiceProfile)
    suspend fun delete(id: String)
}

/**
 * Profil vocal qui lit un livre en [language] : celui enregistré pour cette langue,
 * sinon le profil par défaut de la langue. Seule résolution, pour le Lecteur comme
 * pour la narration lancée sans lui.
 */
suspend fun VoiceProfileRepository.profileFor(preferences: UserPreferences, language: ContentLanguage): VoiceProfile =
    preferences.voiceProfileIdFor(language)?.let { getById(it) } ?: VoiceProfile.defaultFor(preferences, language)
