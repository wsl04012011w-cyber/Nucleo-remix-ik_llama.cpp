package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.util.NucleoLogger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Núcleo Chat", appName)
  }

  @Test
  fun `logger initializes and records session log file`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    NucleoLogger.init(context)
    NucleoLogger.i("Test", "Teste de log do Núcleo Chat")
    NucleoLogger.flushNowBlocking()

    val publicPath = NucleoLogger.getPublicFolderDisplayPath()
    assertTrue(publicPath.startsWith("Downloads/NucleoChat/nucleo_log_"))
    val internalFile = NucleoLogger.getInternalLogFile()
    assertTrue(internalFile != null && internalFile.exists() && internalFile.readText().contains("Teste de log do Núcleo Chat"))
  }

  @Test
  fun `user preferences persist batch size and inference defaults across reads`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = UserPreferencesDataStore(context)
    store.setEngineRuntimeSettings(
      kvCacheTypeK = "Q8_0",
      kvCacheTypeV = "Q8_0",
      flashAttentionMode = "ENABLED",
      useJinjaTemplate = true,
      contextLength = 16384,
      threadCountOverride = 4,
      pinBigCoresAffinity = true,
      useExtraBufts = true,
      useMlock = false,
      batchSize = 1024
    )
    store.setSavedInferenceDefaults(
      systemPrompt = "Responda sempre em tópicos objetivos.",
      temperature = 0.45f,
      topP = 0.85f,
      topK = 25,
      repeatPenalty = 1.15f,
      maxTokens = 2048
    )
    store.setSavedThinkingMode("low")

    val prefs = store.preferencesFlow.first()
    assertEquals(1024, prefs.batchSize)
    assertTrue(prefs.hasSavedInferenceDefaults)
    assertEquals("Responda sempre em tópicos objetivos.", prefs.savedSystemPrompt)
    assertEquals(0.45f, prefs.savedTemperature, 0.001f)
    assertEquals(0.85f, prefs.savedTopP, 0.001f)
    assertEquals(25, prefs.savedTopK)
    assertEquals(1.15f, prefs.savedRepeatPenalty, 0.001f)
    assertEquals(2048, prefs.defaultMaxTokens)
    assertEquals("low", prefs.savedThinkingMode)
  }
}
