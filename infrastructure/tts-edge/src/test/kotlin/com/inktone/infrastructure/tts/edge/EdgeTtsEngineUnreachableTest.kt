package com.inktone.infrastructure.tts.edge

import android.content.ContextWrapper
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.PronunciationRuleApplier
import com.inktone.domain.service.TtsEngineUnreachableException
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

/** Le repli hors ligne de la façade repose sur ce signal : une coupure réseau ne doit jamais passer pour une erreur permanente. */
class EdgeTtsEngineUnreachableTest {

    @Test
    fun une_coupure_reseau_remonte_en_TtsEngineUnreachableException() = runTest {
        val noNetwork = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException("hors ligne")
        }
        val offline = OkHttpClient.Builder().dns(noNetwork).build()
        val engine = EdgeTtsEngine(
            EdgeTtsClient(offline),
            Mp3Decoder(),
            PronunciationRuleApplier(FakePronunciationRuleRepository()),
            ContextWrapper(null),
        )
        val text = "Bonjour"

        try {
            engine.synthesize(
                Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length),
                VoiceProfile(id = "vp", engine = TtsEngineId.EDGE_TTS, voice = "fr-FR-DeniseNeural", language = "fr-FR"),
            )
            fail("la synthèse aurait dû échouer")
        } catch (e: TtsEngineUnreachableException) {
            assertTrue(EdgeTtsClient.isNetworkError(e.cause!!))
        }
    }
}
