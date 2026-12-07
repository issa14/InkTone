package com.inktone.infrastructure.tts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.domain.service.PronunciationRuleApplier
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.valueobject.ContentLanguage
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ADR-031 : upmc reste sur le disque tant que siwis n'est pas prête (elle signale la
 * proposition de remplacement), puis disparaît une fois siwis installée.
 *
 * siwis et le modèle CTC sont déposés à la main par `adb push` dans
 * `<externalFilesDir>/vits-piper-fr_FR-siwis-medium/` et `nemo-ctc-fr-multilang-int8/`.
 */
@RunWith(AndroidJUnit4::class)
class SherpaOnnxReplacedVoiceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val paths = SherpaOnnxModelPaths(context)
    private val ctcPaths = CtcModelPaths(context)
    private val siwis = paths.filesFor(SherpaVoice.FRENCH_SIWIS)
    private val upmcDir = paths.replacedDirsOf(SherpaVoice.FRENCH_SIWIS).single()
    private val service = SherpaOnnxVoiceModelDownloadService(
        context,
        paths,
        ctcPaths,
        VoiceModelDownloader(context),
        SherpaOnnxTtsEngine(paths, CtcForcedAligner(ctcPaths), PronunciationRuleApplier(FakePronunciationRuleRepository())),
    )

    @Before
    fun installe_siwis_et_une_ancienne_voix_upmc() {
        val external = context.getExternalFilesDir(null)
        val staged = File(external, SherpaVoice.FRENCH_SIWIS.dirName)
        if (!siwis.isReady && staged.exists()) staged.copyRecursively(siwis.dir, overwrite = true)
        InstallMarker.write(siwis.dir, SherpaVoice.FRENCH_SIWIS.archiveSha256)
        val stagedCtc = File(external, "nemo-ctc-fr-multilang-int8")
        if (!ctcPaths.isReady && stagedCtc.exists()) stagedCtc.copyRecursively(ctcPaths.dir, overwrite = true)
        assumeTrue("siwis ou le modèle CTC absents", siwis.isReady && ctcPaths.isReady)

        upmcDir.mkdirs()
        File(upmcDir, "fr_FR-upmc-medium.onnx").writeBytes(ByteArray(16))
    }

    @Test
    fun l_ancienne_voix_n_est_signalee_que_tant_que_siwis_manque() {
        assertFalse(service.hasReplacedVoice(ContentLanguage.FRENCH))

        File(siwis.dir, ".install-complete").delete()
        try {
            assertTrue(service.hasReplacedVoice(ContentLanguage.FRENCH))
            assertFalse(service.hasReplacedVoice(ContentLanguage.ENGLISH))
        } finally {
            InstallMarker.write(siwis.dir, SherpaVoice.FRENCH_SIWIS.archiveSha256)
        }
    }

    @Test
    fun siwis_installee_supprime_l_ancienne_voix() = runBlocking {
        val progress = service.downloadVoiceModel(ContentLanguage.FRENCH).toList()

        assertEquals(VoiceDownloadProgress.Complete, progress.last())
        assertFalse("dossier upmc encore présent", upmcDir.exists())
        assertTrue(siwis.isReady)
    }
}
