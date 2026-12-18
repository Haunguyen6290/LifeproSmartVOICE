package com.lifepro.smartvoice.speech

import com.lifepro.smartvoice.speech.AndroidSpeechRecognizer.RecognitionServiceCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidSpeechRecognizerTest {

    private val ownPkg = "com.lifepro.smartvoice"

    @Test
    fun isSelfRecognitionService_detectsFullAndShortComponentNames() {
        assertTrue(AndroidSpeechRecognizer.isSelfRecognitionService(ownPkg, "$ownPkg/.assistant.LifeproVoiceRecognitionService"))
        assertTrue(AndroidSpeechRecognizer.isSelfRecognitionService(ownPkg, "$ownPkg/$ownPkg.assistant.LifeproVoiceRecognitionService"))
        assertFalse(AndroidSpeechRecognizer.isSelfRecognitionService(ownPkg, "com.google.android.tts/.GoogleRecognitionService"))
        assertFalse(AndroidSpeechRecognizer.isSelfRecognitionService(ownPkg, ""))
    }

    @Test
    fun selectExternalService_excludesSelfAndNonExportedOrDisabled() {
        val candidates = listOf(
            RecognitionServiceCandidate(ownPkg, "$ownPkg.assistant.LifeproVoiceRecognitionService", exported = true, enabled = true),
            RecognitionServiceCandidate("com.google.android.googlequicksearchbox", "com.google.Voice", exported = false, enabled = true),
            RecognitionServiceCandidate("com.google.android.tts", "com.google.TtsVoice", exported = true, enabled = false),
            RecognitionServiceCandidate("com.vendor.voice", "com.vendor.VoiceSvc", exported = true, enabled = true)
        )
        val chosen = AndroidSpeechRecognizer.selectExternalService(ownPkg, candidates)
        assertEquals("com.vendor.voice", chosen?.packageName)
    }

    @Test
    fun selectExternalService_prefersGoogleSearchThenTtsThenOtherBeforeAs() {
        val gsa = RecognitionServiceCandidate("com.google.android.googlequicksearchbox", "com.google.Voice", true, true)
        val tts = RecognitionServiceCandidate("com.google.android.tts", "com.google.TtsVoice", true, true)
        val asi = RecognitionServiceCandidate("com.google.android.as", "com.google.AsVoice", true, true)
        val other = RecognitionServiceCandidate("com.other.voice", "com.other.Voice", true, true)

        assertEquals(gsa, AndroidSpeechRecognizer.selectExternalService(ownPkg, listOf(asi, other, tts, gsa)))
        assertEquals(tts, AndroidSpeechRecognizer.selectExternalService(ownPkg, listOf(asi, other, tts, gsa), excluded = setOf(gsa.componentKey)))
        assertEquals(other, AndroidSpeechRecognizer.selectExternalService(ownPkg, listOf(asi, other, tts, gsa), excluded = setOf(gsa.componentKey, tts.componentKey)))
        assertEquals(asi, AndroidSpeechRecognizer.selectExternalService(ownPkg, listOf(asi, other, tts, gsa), excluded = setOf(gsa.componentKey, tts.componentKey, other.componentKey)))
    }

    @Test
    fun selectExternalService_returnsNullWhenOnlySelfStubExists() {
        val candidates = listOf(
            RecognitionServiceCandidate(ownPkg, "$ownPkg.assistant.LifeproVoiceRecognitionService", exported = true, enabled = true)
        )
        assertNull(AndroidSpeechRecognizer.selectExternalService(ownPkg, candidates))
    }
}
