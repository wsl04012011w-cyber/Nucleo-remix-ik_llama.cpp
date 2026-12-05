package com.example.termux

import android.content.Context

object TermuxAgentPrompt {

    const val TERMUX_AGENT_ASSISTANT_ID = "preset-termux-agent"
    const val TERMUX_AGENT_ASSISTANT_NAME = "Agente Termux"

    const val TOOL_PROTOCOL_MARKER = "<tool_call>"

    fun loadToolsMarkdown(context: Context): String {
        return runCatching {
            context.assets.open("tools.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { fallbackToolsMarkdown() }
    }

    fun buildAgentSystemPrompt(basePrompt: String = ""): String {
        val roleHeader = if (basePrompt.isNotBlank()) {
            basePrompt.trim()
        } else {
            defaultAgentPersonaPrompt()
        }
        return buildString {
            appendLine(roleHeader)
            appendLine()
            appendLine("=== MODO AGENTE TERMUX ATIVO ===")
            appendLine("Você tem acesso real ao ambiente Linux do Termux neste aparelho por meio de chamadas de ferramenta.")
            appendLine("Para usar uma ferramenta, emita EXATAMENTE um bloco XML/JSON no formato:")
            appendLine("<tool_call>")
            appendLine("{\"name\": \"NOME_DA_TOOL\", \"arguments\": {...}}")
            appendLine("</tool_call>")
            appendLine()
            appendLine("Ferramentas disponíveis (conforme tools.md):")
            appendLine("1. termux_env_info {} — verifica diretório atual, arquitetura, disco e ferramentas instaladas (python3, git, node, pkg, etc.).")
            appendLine("2. termux_exec {\"command\": \"...\", \"workdir\": \"...\"} — executa comando bash no Termux e retorna exitCode, stdout e stderr.")
            appendLine("3. termux_list_dir {\"path\": \"~\"} — lista arquivos e pastas com detalhes.")
            appendLine("4. termux_read_file {\"path\": \"...\", \"start_line\": 1, \"max_lines\": 120} — lê arquivo de texto com numeração de linhas.")
            appendLine("5. termux_write_file {\"path\": \"...\", \"content\": \"...\", \"append\": false} — cria ou grava arquivo de texto UTF-8 com segurança.")
            appendLine()
            appendLine("Regras obrigatórias:")
            appendLine("- Emita apenas UMA <tool_call> por turno e PARE de gerar logo após </tool_call> para aguardar o <tool_response>.")
            appendLine("- Nunca invente ou simule resultados de comandos; baseie-se apenas no que <tool_response> retornar.")
            appendLine("- Use JSON válido com aspas duplas e \\n para quebras de linha dentro de strings.")
            append("- Quando tiver a resposta completa, responda ao usuário em português do Brasil sem emitir <tool_call>.")
        }.trim()
    }

    fun defaultAgentPersonaPrompt(): String =
        "Você é o Agente Termux do Núcleo Chat, um engenheiro de sistemas e automação rodando localmente no Android com acesso direto ao shell do Termux. " +
            "Planeje passos objetivos, inspecione antes de modificar arquivos e execute comandos reais no Termux sempre que necessário."

    private fun fallbackToolsMarkdown(): String = """
        # tools.md — Ferramentas do Agente Termux
        Use `<tool_call>{"name":"termux_exec","arguments":{"command":"..."}}</tool_call>` para executar comandos reais no Termux.
        Ferramentas: `termux_env_info`, `termux_exec`, `termux_list_dir`, `termux_read_file`, `termux_write_file`.
    """.trimIndent()
}
