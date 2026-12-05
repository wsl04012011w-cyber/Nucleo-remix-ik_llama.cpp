package com.example.termux

data class ParsedToolCall(
    val name: String,
    val arguments: Map<String, Any?>,
    val rawBlock: String,
    val blockStartIndex: Int,
    val blockEndIndex: Int
)

data class TermuxToolExecutionOutput(
    val toolName: String,
    val summary: String,
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val errorMessage: String
) {
    fun toModelObservation(): String = buildString {
        appendLine("tool: $toolName")
        appendLine("success: $success")
        appendLine("exitCode: $exitCode")
        if (errorMessage.isNotBlank()) {
            appendLine("error: $errorMessage")
        }
        if (stdout.isNotBlank()) {
            appendLine("stdout:")
            appendLine(truncateForContext(stdout, MAX_OBSERVATION_STREAM_CHARS))
        } else {
            appendLine("stdout: (vazio)")
        }
        if (stderr.isNotBlank()) {
            appendLine("stderr:")
            appendLine(truncateForContext(stderr, MAX_OBSERVATION_STREAM_CHARS / 2))
        }
    }.trim()

    fun toUiDetailText(): String = buildString {
        appendLine(summary)
        if (errorMessage.isNotBlank()) {
            appendLine("Erro: $errorMessage")
        }
        if (stdout.isNotBlank()) {
            appendLine(truncateForContext(stdout, MAX_UI_DETAIL_CHARS))
        }
        if (stderr.isNotBlank()) {
            appendLine("[stderr]")
            appendLine(truncateForContext(stderr, MAX_UI_DETAIL_CHARS / 2))
        }
    }.trim()

    companion object {
        private const val MAX_OBSERVATION_STREAM_CHARS = 3500
        private const val MAX_UI_DETAIL_CHARS = 4000

        private fun truncateForContext(text: String, limit: Int): String {
            if (text.length <= limit) return text
            val omitted = text.length - limit
            return text.take(limit) + "\n... [truncado: +$omitted caracteres omitidos]"
        }
    }
}

object TermuxToolParser {

    private val THINKING_BLOCK_REGEX = Regex(
        "(?s)(?:<\\|channel\\|?>\\s*(?:thought|reasoning).*?(?:<channel\\|>|<\\|/channel\\|>|<\\|channel\\|>)|<think>.*?</think>|<\\|think\\|>.*?<\\|/think\\|>|<thought>.*?</thought>)"
    )

    private val TOOL_CALL_REGEX = Regex("(?is)<tool_call>\\s*([\\s\\S]*?)\\s*</tool_call>")
    private val CODE_FENCE_REGEX = Regex("(?is)^```(?:json)?\\s*([\\s\\S]*?)\\s*```$")

    fun extractFirstToolCall(rawAssistantOutput: String): ParsedToolCall? {
        if (rawAssistantOutput.isBlank()) return null

        // Mascara blocos de pensamento mantendo os índices exatos da string original
        val maskedWithoutThoughts = THINKING_BLOCK_REGEX.replace(rawAssistantOutput) { m ->
            " ".repeat(m.value.length)
        }
        val match = TOOL_CALL_REGEX.find(maskedWithoutThoughts) ?: return null
        val innerRaw = match.groupValues.getOrNull(1)?.trim().orEmpty()
        if (innerRaw.isBlank()) return null

        val cleanedJson = CODE_FENCE_REGEX.find(innerRaw)?.groupValues?.getOrNull(1)?.trim() ?: innerRaw
        val jsonObj = parseJsonObjectResilient(cleanedJson) ?: return null
        val name = (jsonObj["name"] as? String)?.trim().orEmpty()
        if (name.isBlank()) return null

        @Suppress("UNCHECKED_CAST")
        val argsMap = (jsonObj["arguments"] as? Map<String, Any?>) ?: emptyMap()

        val startIdx = match.range.first
        val endIdx = match.range.last + 1
        return ParsedToolCall(
            name = name,
            arguments = argsMap,
            rawBlock = rawAssistantOutput.substring(startIdx, endIdx),
            blockStartIndex = startIdx,
            blockEndIndex = endIdx
        )
    }

    private fun parseJsonObjectResilient(candidate: String): Map<String, Any?>? {
        runCatching {
            val parsed = JsonMiniParser(candidate).parseTopLevelObject()
            if (parsed != null) return parsed
        }
        val firstBrace = candidate.indexOf('{')
        val lastBrace = candidate.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            runCatching {
                val parsed = JsonMiniParser(candidate.substring(firstBrace, lastBrace + 1)).parseTopLevelObject()
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private class JsonMiniParser(private val src: String) {
        private var pos = 0

        fun parseTopLevelObject(): Map<String, Any?>? {
            skipWhitespace()
            if (pos >= src.length || src[pos] != '{') return null
            val obj = parseObject()
            skipWhitespace()
            return if (pos == src.length) obj else null
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected EOF")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expectChar('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expectChar(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expectChar('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expectChar('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Unknown escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            var isFloat = false
            while (pos < src.length) {
                val ch = src[pos]
                if (ch in '0'..'9') {
                    pos++
                } else if (ch == '.' || ch == 'e' || ch == 'E' || ch == '+' || ch == '-') {
                    if (ch == '-' && pos > start && src[pos - 1] != 'e' && src[pos - 1] != 'E') break
                    if (ch == '+' && pos > start && src[pos - 1] != 'e' && src[pos - 1] != 'E') break
                    isFloat = true
                    pos++
                } else {
                    break
                }
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun <T> expectLiteral(literal: String, value: T): T {
            if (!src.startsWith(literal, pos)) {
                throw IllegalArgumentException("Expected '$literal' at $pos")
            }
            pos += literal.length
            return value
        }

        private fun expectChar(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos++
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }
    }
}

object TermuxCommandBuilder {

    fun quotePosixArg(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    fun expandHomePathForShell(rawPath: String): String {
        val trimmed = rawPath.trim().ifBlank { "~" }
        return when {
            trimmed == "~" -> TermuxBridge.TERMUX_HOME
            trimmed.startsWith("~/") -> TermuxBridge.TERMUX_HOME + "/" + trimmed.removePrefix("~/")
            else -> trimmed
        }
    }

    fun buildEnvInfoCommand(): String = """
        echo "HOME=${'$'}HOME"
        echo "PWD=${'$'}(pwd)"
        echo "USER=${'$'}(whoami)"
        echo "ARCH=${'$'}(uname -m)"
        echo "DISK:"
        df -h "${TermuxBridge.TERMUX_HOME}" 2>/dev/null | tail -n 2
        echo "BINARIES:"
        for bin in bash python3 node npm git curl wget clang make cmake ffmpeg pkg; do
          if command -v "${'$'}bin" >/dev/null 2>&1; then
            echo "  ${'$'}bin: ${'$'}(command -v "${'$'}bin")"
          fi
        done
    """.trimIndent()

    fun buildListDirCommand(path: String): String {
        val expanded = expandHomePathForShell(path)
        return "ls -la -- ${quotePosixArg(expanded)}"
    }

    fun buildReadFileCommand(path: String, startLine: Int, maxLines: Int): String {
        val expanded = expandHomePathForShell(path)
        val safeStart = startLine.coerceAtLeast(1)
        val safeCount = maxLines.coerceIn(1, 300)
        val endLine = safeStart + safeCount - 1
        val qPath = quotePosixArg(expanded)
        return "if [ ! -f $qPath ]; then echo \"Arquivo não encontrado: $expanded\" >&2; exit 1; fi; " +
            "nl -ba $qPath | sed -n '${safeStart},${endLine}p'"
    }

    fun buildWriteFileCommand(path: String, content: String, append: Boolean): String {
        val expanded = expandHomePathForShell(path)
        val qPath = quotePosixArg(expanded)
        val encoded = encodeBase64Utf8(content.toByteArray(Charsets.UTF_8))
        val redirectOp = if (append) ">>" else ">"
        return "mkdir -p \"\$(dirname $qPath)\" && " +
            "printf '%s' ${quotePosixArg(encoded)} | base64 -d $redirectOp $qPath && " +
            "wc -c $qPath"
    }

    private val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    internal fun encodeBase64Utf8(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            val triplet = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triplet ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triplet ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triplet ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triplet and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }
}

class TermuxToolExecutor(private val bridge: TermuxBridge) {

    suspend fun execute(call: ParsedToolCall, defaultWorkdir: String = TermuxBridge.TERMUX_HOME): TermuxToolExecutionOutput {
        val workdirArg = (call.arguments["workdir"] as? String)
            ?.takeIf { it.isNotBlank() }
            ?.let { TermuxCommandBuilder.expandHomePathForShell(it) }
            ?: defaultWorkdir

        return when (call.name.lowercase()) {
            "termux_env_info" -> {
                val res = bridge.executeShellCommand(
                    command = TermuxCommandBuilder.buildEnvInfoCommand(),
                    workdir = workdirArg
                )
                TermuxToolExecutionOutput(
                    toolName = "termux_env_info",
                    summary = "Inspeção do ambiente Termux",
                    success = res.success,
                    exitCode = res.exitCode,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    errorMessage = res.errorMessage
                )
            }

            "termux_exec" -> {
                val cmd = (call.arguments["command"] as? String)?.trim().orEmpty()
                if (cmd.isBlank()) {
                    return invalidArgs("termux_exec", "Parâmetro obrigatório 'command' ausente ou vazio.")
                }
                val res = bridge.executeShellCommand(
                    command = cmd,
                    workdir = workdirArg,
                    timeoutMs = 35_000L
                )
                TermuxToolExecutionOutput(
                    toolName = "termux_exec",
                    summary = "$ $cmd",
                    success = res.success,
                    exitCode = res.exitCode,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    errorMessage = res.errorMessage
                )
            }

            "termux_list_dir" -> {
                val path = (call.arguments["path"] as? String)?.trim().orEmpty().ifBlank { "~" }
                val res = bridge.executeShellCommand(
                    command = TermuxCommandBuilder.buildListDirCommand(path),
                    workdir = workdirArg
                )
                TermuxToolExecutionOutput(
                    toolName = "termux_list_dir",
                    summary = "ls -la $path",
                    success = res.success,
                    exitCode = res.exitCode,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    errorMessage = res.errorMessage
                )
            }

            "termux_read_file" -> {
                val path = (call.arguments["path"] as? String)?.trim().orEmpty()
                if (path.isBlank()) {
                    return invalidArgs("termux_read_file", "Parâmetro obrigatório 'path' ausente.")
                }
                val startLine = (call.arguments["start_line"] as? Number)?.toInt() ?: 1
                val maxLines = (call.arguments["max_lines"] as? Number)?.toInt() ?: 120
                val res = bridge.executeShellCommand(
                    command = TermuxCommandBuilder.buildReadFileCommand(path, startLine, maxLines),
                    workdir = workdirArg
                )
                TermuxToolExecutionOutput(
                    toolName = "termux_read_file",
                    summary = "Ler $path (linhas $startLine..${startLine + maxLines.coerceIn(1, 300) - 1})",
                    success = res.success,
                    exitCode = res.exitCode,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    errorMessage = res.errorMessage
                )
            }

            "termux_write_file" -> {
                val path = (call.arguments["path"] as? String)?.trim().orEmpty()
                val content = call.arguments["content"] as? String
                val append = call.arguments["append"] as? Boolean ?: false
                if (path.isBlank() || content == null) {
                    return invalidArgs("termux_write_file", "Parâmetros 'path' e 'content' são obrigatórios.")
                }
                val res = bridge.executeShellCommand(
                    command = TermuxCommandBuilder.buildWriteFileCommand(path, content, append),
                    workdir = workdirArg
                )
                TermuxToolExecutionOutput(
                    toolName = "termux_write_file",
                    summary = if (append) "Acrescentar em $path" else "Gravar $path",
                    success = res.success,
                    exitCode = res.exitCode,
                    stdout = res.stdout,
                    stderr = res.stderr,
                    errorMessage = res.errorMessage
                )
            }

            else -> invalidArgs(
                call.name,
                "Ferramenta desconhecida '${call.name}'. Disponíveis: termux_env_info, termux_exec, termux_list_dir, termux_read_file, termux_write_file."
            )
        }
    }

    private fun invalidArgs(toolName: String, message: String) = TermuxToolExecutionOutput(
        toolName = toolName,
        summary = "$toolName (erro de parâmetros)",
        success = false,
        exitCode = -1,
        stdout = "",
        stderr = "",
        errorMessage = message
    )
}
