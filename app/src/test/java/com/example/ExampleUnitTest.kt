package com.example

import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.repository.detectVisionSupportHint
import com.example.engine.BATCH_SIZE_STEPS
import com.example.engine.CONTEXT_SIZE_STEPS
import com.example.engine.DEFAULT_BATCH_SIZE
import com.example.engine.DEFAULT_STREAMING_UPDATE_INTERVAL_MS
import com.example.engine.EngineRuntimeConfig
import com.example.engine.FlashAttentionMode
import com.example.engine.KvCacheType
import com.example.engine.MAX_BATCH_SIZE
import com.example.engine.MAX_STREAMING_UPDATE_INTERVAL_MS
import com.example.engine.MIN_BATCH_SIZE
import com.example.engine.MIN_STREAMING_UPDATE_INTERVAL_MS
import com.example.engine.STREAMING_INTERVAL_STEPS_MS
import com.example.engine.clampBatchSize
import com.example.engine.clampStreamingUpdateIntervalMs
import com.example.engine.compressHistoryDeterministically
import com.example.engine.estimateRamCeilingContext
import com.example.engine.formatContextTokensLabel
import com.example.engine.formatStreamingIntervalLabel
import com.example.engine.snapBatchSizeToStep
import com.example.engine.splitTextIntoChunks
import com.example.engine.stripThinkingBlocks
import com.example.termux.TermuxAgentPrompt
import com.example.termux.TermuxCommandBuilder
import com.example.termux.TermuxToolParser
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownBlocks
import com.example.ui.components.splitAssistantContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun parseMarkdownBlocks_handlesHeadingsCodeBlocksAndTables() {
    val markdown = """
      # Título principal
      Texto com ==grifo destacado== e **negrito**.

      ```kotlin
      fun hello() = println("ok")
      ```

      | Modelo | Velocidade |
      | --- | --- |
      | Qwen 3.5 | 18 tok/s |
    """.trimIndent()

    val blocks = parseMarkdownBlocks(markdown)
    assertEquals(4, blocks.size)
    assertTrue(blocks[0] is MarkdownBlock.Heading)
    assertTrue(blocks[1] is MarkdownBlock.Paragraph)
    val code = blocks[2] as MarkdownBlock.CodeBlock
    assertEquals("kotlin", code.language)
    assertTrue(code.isClosed)
    val table = blocks[3] as MarkdownBlock.Table
    assertEquals(listOf("Modelo", "Velocidade"), table.headers)
    assertEquals(listOf(listOf("Qwen 3.5", "18 tok/s")), table.rows)
  }

  @Test
  fun splitAssistantContent_transitionsThinkingStateCleanly() {
    val streaming = splitAssistantContent("<think>\nAnalisando passos...", isCurrentlyStreaming = true)
    assertTrue(streaming.isThinking)
    assertTrue(streaming.isThinkingInProgress)
    assertEquals("", streaming.mainBody)

    val completed = splitAssistantContent(
      "<think>\nAnalisando passos...\n</think>\n\nResposta final.",
      isCurrentlyStreaming = true
    )
    assertTrue(completed.isThinking)
    assertFalse(completed.isThinkingInProgress)
    assertEquals("Analisando passos...", completed.collapsibleBody)
    assertEquals("Resposta final.", completed.mainBody)
  }

  @Test
  fun splitAssistantContent_handlesGemma4ChannelThoughtAndEmptyBlocks() {
    val streaming = splitAssistantContent(
      "<|channel>thought\nAnalisando a pergunta do usuário...",
      isCurrentlyStreaming = true
    )
    assertTrue(streaming.isThinking)
    assertTrue(streaming.isThinkingInProgress)
    assertEquals("Pensando...", streaming.headerTitle)
    assertEquals("Analisando a pergunta do usuário...", streaming.collapsibleBody)
    assertEquals("", streaming.mainBody)

    val completed = splitAssistantContent(
      "<|channel>thought\nPasso 1: calcular.\n<channel|>Aqui está a resposta final.<turn|>",
      isCurrentlyStreaming = false
    )
    assertTrue(completed.isThinking)
    assertFalse(completed.isThinkingInProgress)
    assertEquals("Pensamento", completed.headerTitle)
    assertEquals("Passo 1: calcular.", completed.collapsibleBody)
    assertEquals("Aqui está a resposta final.", completed.mainBody)

    val emptyBlock = splitAssistantContent(
      "<|channel>thought\n<channel|>Resposta direta sem pensamento.",
      isCurrentlyStreaming = false
    )
    assertFalse(emptyBlock.isThinking)
    assertEquals("", emptyBlock.headerTitle)
    assertEquals("", emptyBlock.collapsibleBody)
    assertEquals("Resposta direta sem pensamento.", emptyBlock.mainBody)
  }

  @Test
  fun stripThinkingBlocks_removesGemma4ChannelAndLegacyThinkFromHistory() {
    val gemmaTurn = "<|channel>thought\nRaciocínio longo interno.\n<channel|>Olá! Posso ajudar com isso.<turn|>"
    assertEquals("Olá! Posso ajudar com isso.", stripThinkingBlocks(gemmaTurn))

    val legacyTurn = "<think>\nPensando...\n</think>\nResposta objetiva."
    assertEquals("Resposta objetiva.", stripThinkingBlocks(legacyTurn))
  }

  @Test
  fun splitTextIntoChunks_preservesAll100KbContentWithoutLoss() {
    val line = "Linha de teste com conteúdo extenso para validar leitura integral de arquivo grande 0123456789.\n"
    val fullText = line.repeat(1150) // > 100 KB
    assertTrue(fullText.length > 100_000)

    val chunks = splitTextIntoChunks(fullText, maxChars = 12_000)
    assertTrue(chunks.size >= 8)
    assertTrue(chunks.all { it.length <= 12_000 })
    assertEquals(fullText, chunks.joinToString(""))
  }

  @Test
  fun engineRuntimeConfig_hasExpectedDefaultsAnd128KContextRange() {
    val defaults = EngineRuntimeConfig()
    assertEquals("F16", defaults.kvCacheTypeK)
    assertEquals("F16", defaults.kvCacheTypeV)
    assertEquals("ENABLED", defaults.flashAttentionMode)
    assertTrue(defaults.useJinjaTemplate)
    assertEquals(8192, defaults.contextLength)
    assertEquals(0, defaults.threadCountOverride)
    assertTrue(defaults.pinBigCoresAffinity)
    assertTrue(defaults.useExtraBufts)
    assertFalse(defaults.useMlock)
    assertEquals(DEFAULT_BATCH_SIZE, defaults.batchSize)
    assertEquals(131072, CONTEXT_SIZE_STEPS.last())
    assertEquals("8K", formatContextTokensLabel(8192))
    assertEquals("128K", formatContextTokensLabel(131072))
    assertEquals(listOf("F16", "Q8_0", "Q5_1", "Q5_0", "Q4_1", "Q4_0"), KvCacheType.entries.map { it.id })
    assertEquals(listOf("AUTO", "ENABLED", "DISABLED"), FlashAttentionMode.entries.map { it.id })
  }

  @Test
  fun batchSize_clampsAndSnapsAcrossSupportedSteps() {
    assertEquals(128, MIN_BATCH_SIZE)
    assertEquals(4096, MAX_BATCH_SIZE)
    assertEquals(512, DEFAULT_BATCH_SIZE)
    assertEquals(128, BATCH_SIZE_STEPS.first())
    assertEquals(4096, BATCH_SIZE_STEPS.last())
    assertTrue(BATCH_SIZE_STEPS.contains(1024))
    assertEquals(128, clampBatchSize(32))
    assertEquals(4096, clampBatchSize(8192))
    assertEquals(512, snapBatchSizeToStep(500))
    assertEquals(1024, snapBatchSizeToStep(1000))
    assertEquals(2048, snapBatchSizeToStep(2100))
  }

  @Test
  fun estimateRamCeilingContext_scalesWithMemoryAndKvQuantization() {
    val lowRamF16 = estimateRamCeilingContext(
      availMb = 900L,
      totalMb = 4096L,
      modelMb = 1400L,
      isModelAlreadyMapped = true,
      kvK = "F16",
      kvV = "F16",
      flashAttnMode = "AUTO"
    )
    val lowRamQ4 = estimateRamCeilingContext(
      availMb = 900L,
      totalMb = 4096L,
      modelMb = 1400L,
      isModelAlreadyMapped = true,
      kvK = "Q4_0",
      kvV = "Q4_0",
      flashAttnMode = "AUTO"
    )
    assertTrue(lowRamQ4 >= lowRamF16)
    assertTrue(lowRamF16 in 4096..32768)

    val highRamCeiling = estimateRamCeilingContext(
      availMb = 6400L,
      totalMb = 12288L,
      modelMb = 1600L,
      isModelAlreadyMapped = true,
      kvK = "Q8_0",
      kvV = "Q8_0",
      flashAttnMode = "ENABLED"
    )
    assertEquals(131072, highRamCeiling)
  }

  @Test
  fun compressHistoryDeterministically_stripsThinkTagsAndBoundsOutput() {
    val older = listOf(
      MessageEntity(
        conversationId = "c1",
        role = MessageRole.USER,
        content = "Analise meu código Kotlin por favor."
      ),
      MessageEntity(
        conversationId = "c1",
        role = MessageRole.ASSISTANT,
        content = "<think>raciocínio interno longo</think>Encontrei dois pontos de melhoria na arquitetura."
      )
    )
    val compressed = compressHistoryDeterministically(older, maxChars = 400)
    assertTrue(compressed.contains("Usuário:"))
    assertTrue(compressed.contains("Assistente:"))
    assertFalse(compressed.contains("raciocínio interno longo"))
    assertTrue(compressed.length <= 400)
  }

  @Test
  fun streamingUpdateInterval_clampsAndFormatsExpectedRange() {
    assertEquals(100L, MIN_STREAMING_UPDATE_INTERVAL_MS)
    assertEquals(10_000L, MAX_STREAMING_UPDATE_INTERVAL_MS)
    assertEquals(1000L, DEFAULT_STREAMING_UPDATE_INTERVAL_MS)
    assertEquals(100L, STREAMING_INTERVAL_STEPS_MS.first())
    assertEquals(10_000L, STREAMING_INTERVAL_STEPS_MS.last())
    assertEquals(100L, clampStreamingUpdateIntervalMs(10L))
    assertEquals(10_000L, clampStreamingUpdateIntervalMs(30_000L))
    assertEquals("100 ms", formatStreamingIntervalLabel(100L))
    assertEquals("1 s", formatStreamingIntervalLabel(1000L))
    assertEquals("1.5 s", formatStreamingIntervalLabel(1500L))
    assertEquals("10 s", formatStreamingIntervalLabel(10_000L))
  }

  @Test
  fun detectVisionSupportHint_recognizesOmniVlAndIntegratedModels() {
    assertTrue(detectVisionSupportHint("Qwen2.5-Omni-3B-Q4_K_M"))
    assertTrue(detectVisionSupportHint("Model-Omini-2B-Q8_0"))
    assertTrue(detectVisionSupportHint("Qwen3-VL-2B-Instruct-Q4_K_M"))
    assertTrue(detectVisionSupportHint("MiniCPM-V-2_6-Q4_K_M"))
    assertTrue(detectVisionSupportHint("gemma-3n-E2B-it-Q4_K_M"))
    assertTrue(detectVisionSupportHint("gemma-4-E2B-it-Q4_K_M"))
    assertFalse(detectVisionSupportHint("gemma-3-1b-it-Q4_K_M"))
    assertFalse(detectVisionSupportHint("Llama-3.2-3B-Instruct-Q4_K_M"))
  }

  @Test
  fun termuxToolParser_extractsToolCallAndIgnoresThinkingBlocks() {
    val raw = """
      <|channel>thought
      Exemplo hipotético: <tool_call>{"name":"termux_exec","arguments":{"command":"rm -rf /fake"}}</tool_call>
      <channel|>Vou verificar os arquivos no Termux.
      <tool_call>
      ```json
      {"name": "termux_list_dir", "arguments": {"path": "~/projetos"}}
      ```
      </tool_call>
    """.trimIndent()

    val parsed = TermuxToolParser.extractFirstToolCall(raw)
    assertNotNull(parsed)
    assertEquals("termux_list_dir", parsed?.name)
    assertEquals("~/projetos", parsed?.arguments?.get("path"))
    assertEquals(
      parsed?.rawBlock,
      raw.substring(parsed!!.blockStartIndex, parsed.blockEndIndex)
    )
    assertTrue(parsed.blockStartIndex > raw.indexOf("<channel|>"))

    val invalid = TermuxToolParser.extractFirstToolCall("<tool_call>{broken json</tool_call>")
    assertNull(invalid)
  }

  @Test
  fun termuxCommandBuilder_escapesPosixArgsAndBuildsSafeCommands() {
    assertEquals("'it'\"'\"'s safe'", TermuxCommandBuilder.quotePosixArg("it's safe"))
    assertEquals("/data/data/com.termux/files/home", TermuxCommandBuilder.expandHomePathForShell("~"))
    assertEquals(
      "/data/data/com.termux/files/home/scripts/run.sh",
      TermuxCommandBuilder.expandHomePathForShell("~/scripts/run.sh")
    )

    val readCmd = TermuxCommandBuilder.buildReadFileCommand("~/notes.txt", startLine = 0, maxLines = 500)
    assertTrue(readCmd.contains("'/data/data/com.termux/files/home/notes.txt'"))
    assertTrue(readCmd.contains("sed -n '1,300p'"))

    val writeCmd = TermuxCommandBuilder.buildWriteFileCommand("~/hello.txt", "Olá Termux!", append = false)
    assertTrue(writeCmd.contains("base64 -d > '/data/data/com.termux/files/home/hello.txt'"))
    assertEquals("T2zDoSBUZXJtdXgh", TermuxCommandBuilder.encodeBase64Utf8("Olá Termux!".toByteArray(Charsets.UTF_8)))
  }

  @Test
  fun termuxAgentPrompt_includesProtocolAndAllTools() {
    val prompt = TermuxAgentPrompt.buildAgentSystemPrompt("Base custom")
    assertTrue(prompt.contains("Base custom"))
    assertTrue(prompt.contains("<tool_call>"))
    assertTrue(prompt.contains("termux_env_info"))
    assertTrue(prompt.contains("termux_exec"))
    assertTrue(prompt.contains("termux_list_dir"))
    assertTrue(prompt.contains("termux_read_file"))
    assertTrue(prompt.contains("termux_write_file"))
  }

  @Test
  fun splitAssistantContent_and_stripThinkingBlocks_handleNucleoToolBlocks() {
    val msg = """
      <|channel>thought
      Preciso listar o diretório.
      <channel|>
      <nucleo_tool name="termux_list_dir" status="done" exit="0">
      ls -la ~
      tools.md
      </nucleo_tool>
      Encontrei o arquivo `tools.md` na sua pasta home.
    """.trimIndent()

    val split = splitAssistantContent(msg, isCurrentlyStreaming = false)
    assertTrue(split.isThinking)
    assertEquals("Preciso listar o diretório.", split.collapsibleBody)
    assertEquals(1, split.toolExecutions.size)
    assertEquals("termux_list_dir", split.toolExecutions[0].name)
    assertEquals("done", split.toolExecutions[0].status)
    assertEquals(0, split.toolExecutions[0].exitCode)
    assertTrue(split.toolExecutions[0].detail.contains("tools.md"))
    assertEquals("Encontrei o arquivo `tools.md` na sua pasta home.", split.mainBody)

    val stripped = stripThinkingBlocks(msg)
    assertFalse(stripped.contains("Preciso listar o diretório."))
    assertTrue(stripped.contains("[Termux termux_list_dir (exit=0):"))
    assertTrue(stripped.contains("Encontrei o arquivo `tools.md` na sua pasta home."))
  }
}
