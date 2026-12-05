# tools.md — Ferramentas do Agente Termux (Núcleo Chat)

Este documento descreve como o modelo deve invocar ferramentas reais no ambiente Linux do **Termux** conectado ao dispositivo Android.

---

## Formato Obrigatório de Chamada

Quando precisar inspecionar arquivos, executar comandos, rodar scripts ou verificar o ambiente no Termux, emita **exatamente um** bloco `<tool_call>` contendo um objeto JSON válido com `name` e `arguments`:

```xml
<tool_call>
{"name": "NOME_DA_FERRAMENTA", "arguments": { ... }}
</tool_call>
```

### Regras de Execução Agêntica

1. **Nunca invente saídas** de comandos, conteúdos de arquivos ou códigos de saída. Sempre chame a ferramenta e aguarde o bloco `<tool_response>` com o resultado real.
2. **Uma chamada por turno**: após emitir `<tool_call>...</tool_call>`, pare imediatamente e aguarde o retorno da ferramenta antes de prosseguir.
3. **JSON estrito**: use aspas duplas válidas em todas as chaves e strings; escape quebras de linha como `\n` dentro de strings JSON.
4. **Caminhos no Termux**:
   - Home do Termux: `/data/data/com.termux/files/home` (atalho `~`)
   - Binários instalados via `pkg`: `/data/data/com.termux/files/usr/bin`
   - Armazenamento compartilhado (se autorizado via `termux-setup-storage`): `~/storage/shared`
5. **Segurança e Destrutividade**: evite comandos destrutivos irreversíveis (`rm -rf /`, sobrescrever arquivos críticos do sistema) sem solicitação explícita do usuário.
6. **Resposta final**: quando já tiver todas as informações necessárias do `<tool_response>`, responda ao usuário em português do Brasil de forma clara, sem emitir outro `<tool_call>`.

---

## Catálogo de Ferramentas

### 1. `termux_env_info`
Inspeciona o ambiente Termux atual: diretório home, arquitetura, espaço livre em disco e ferramentas instaladas (`python3`, `git`, `node`, `pkg`, `clang`, `curl`, `ffmpeg`).

- **Parâmetros (`arguments`)**: `{}` (nenhum parâmetro obrigatório)
- **Exemplo**:
```xml
<tool_call>
{"name": "termux_env_info", "arguments": {}}
</tool_call>
```

---

### 2. `termux_exec`
Executa um comando shell (`bash -c`) dentro do Termux e retorna `exitCode`, `stdout` e `stderr`.

- **Parâmetros (`arguments`)**:
  - `command` *(string, obrigatório)*: comando bash a executar.
  - `workdir` *(string, opcional)*: diretório de trabalho. Padrão: `/data/data/com.termux/files/home`.
- **Exemplo**:
```xml
<tool_call>
{"name": "termux_exec", "arguments": {"command": "python3 --version && ls -la ~/projetos", "workdir": "/data/data/com.termux/files/home"}}
</tool_call>
```

---

### 3. `termux_list_dir`
Lista arquivos e diretórios com permissões, tamanho e data de modificação (`ls -la`).

- **Parâmetros (`arguments`)**:
  - `path` *(string, opcional)*: caminho do diretório a listar. Padrão: `~`.
- **Exemplo**:
```xml
<tool_call>
{"name": "termux_list_dir", "arguments": {"path": "~/projetos"}}
</tool_call>
```

---

### 4. `termux_read_file`
Lê o conteúdo de um arquivo de texto no Termux com numeração de linhas, limitado para caber no contexto do modelo.

- **Parâmetros (`arguments`)**:
  - `path` *(string, obrigatório)*: caminho do arquivo.
  - `start_line` *(inteiro, opcional)*: linha inicial (base 1). Padrão: `1`.
  - `max_lines` *(inteiro, opcional)*: quantidade máxima de linhas a ler (máximo `300`). Padrão: `120`.
- **Exemplo**:
```xml
<tool_call>
{"name": "termux_read_file", "arguments": {"path": "~/projetos/app.py", "start_line": 1, "max_lines": 120}}
</tool_call>
```

---

### 5. `termux_write_file`
Cria ou atualiza um arquivo de texto UTF-8 no Termux de forma segura (sem problemas de escape com aspas ou `$`).

- **Parâmetros (`arguments`)**:
  - `path` *(string, obrigatório)*: caminho do arquivo de destino (cria diretórios pai automaticamente se necessário).
  - `content` *(string, obrigatório)*: conteúdo completo a gravar no arquivo.
  - `append` *(booleano, opcional)*: `true` para acrescentar ao final do arquivo; `false` (padrão) para sobrescrever.
- **Exemplo**:
```xml
<tool_call>
{"name": "termux_write_file", "arguments": {"path": "~/hello.py", "content": "print('Olá do Termux!')\n", "append": false}}
</tool_call>
```
