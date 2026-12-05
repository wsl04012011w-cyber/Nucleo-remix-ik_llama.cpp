package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.termux.TermuxBridge
import com.example.ui.components.MarkdownFormattedText
import com.example.ui.components.NucleoIcons
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.TagAmberBg
import com.example.ui.theme.TagAmberFg
import com.example.ui.theme.TagGreenBg
import com.example.ui.theme.TagGreenFg
import com.example.ui.viewmodel.NucleoViewModel
import com.example.util.NucleoLogger
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: NucleoViewModel,
    onBack: () -> Unit,
    onOpenInferenceSettings: () -> Unit,
    onOpenAssistants: () -> Unit,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val conversationsCount by viewModel.totalConversationsCount.collectAsStateWithLifecycle()
    val messagesCount by viewModel.totalMessagesCount.collectAsStateWithLifecycle()
    val assistants by viewModel.allAssistants.collectAsStateWithLifecycle()
    val termuxStatus by viewModel.termuxStatus.collectAsStateWithLifecycle()
    val termuxTesting by viewModel.termuxTesting.collectAsStateWithLifecycle()

    var showClearDialog by remember { mutableStateOf(false) }
    var showToolsMarkdownDialog by remember { mutableStateOf(false) }
    val toolsMarkdownText = remember { viewModel.loadToolsMarkdown() }
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val logPathLabel = remember { NucleoLogger.getPublicFolderDisplayPath() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshTermuxStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val termuxPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshTermuxStatus()
        if (granted) {
            viewModel.connectAndVerifyTermux { _, msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Permissão do Termux negada. Libere em Informações do app se necessário."
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 720.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Navigation Links Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            SettingsLinkRow(
                                icon = NucleoIcons.Tune,
                                title = "Ajustes de inferência",
                                subtitle = "Temperatura, contexto até 128K, batch, KV cache e prompt",
                                onClick = onOpenInferenceSettings
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsLinkRow(
                                icon = NucleoIcons.Psychology,
                                title = "Assistentes & Prompts",
                                subtitle = "${assistants.size} assistentes salvos localmente",
                                onClick = onOpenAssistants
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsLinkRow(
                                icon = NucleoIcons.Memory,
                                title = "Modelos & Engine",
                                subtitle = "Catálogo de slots GGUF e modo estrutural",
                                onClick = onOpenModels
                            )
                        }
                    }

                    // Termux Integration & Agent Tools Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("termux_settings_card")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = NucleoIcons.Terminal,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Termux & Agente Local",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                val badgeBg = when {
                                    termuxStatus.isConnected -> TagGreenBg
                                    termuxStatus.isTermuxInstalled -> TagAmberBg
                                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                                val badgeFg = when {
                                    termuxStatus.isConnected -> TagGreenFg
                                    termuxStatus.isTermuxInstalled -> TagAmberFg
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val badgeLabel = when {
                                    termuxStatus.isConnected -> "Conectado"
                                    termuxStatus.isTermuxInstalled -> "Pendente"
                                    else -> "Não instalado"
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = badgeBg
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Permite que o modelo local execute comandos, leia e grave arquivos no Termux usando ferramentas reais (<tool_call>) e prompt agêntico.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "1. App Termux: ${if (termuxStatus.isTermuxInstalled) "Instalado (com.termux)" else "Não detectado"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "2. Permissão Android: ${if (termuxStatus.hasRunCommandPermission) "Concedida" else "Pendente"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "3. Comando no Termux (allow-external-apps=true):",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = TermuxBridge.ALLOW_EXTERNAL_APPS_COMMAND,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .horizontalScroll(rememberScrollState())
                                                    .padding(10.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboardManager.setText(
                                                    AnnotatedString(TermuxBridge.ALLOW_EXTERNAL_APPS_COMMAND)
                                                )
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Comando copiado! Cole e execute dentro do Termux.")
                                                }
                                            },
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                                .testTag("copy_termux_command_button")
                                        ) {
                                            Icon(
                                                imageVector = NucleoIcons.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copiar", style = MaterialTheme.typography.labelLarge)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (!viewModel.openTermuxApp()) {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Instale o Termux (F-Droid / GitHub) primeiro.")
                                                    }
                                                }
                                            },
                                            enabled = termuxStatus.isTermuxInstalled,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                                .testTag("open_termux_app_button")
                                        ) {
                                            Icon(
                                                imageVector = NucleoIcons.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Abrir Termux", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }

                            if (!termuxStatus.lastError.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = termuxStatus.lastError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else if (termuxStatus.isConnected && termuxStatus.lastTestOutput.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Último handshake: ${termuxStatus.lastTestOutput.replace("\n", " • ")}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = TagGreenFg
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = {
                                    if (!termuxStatus.isTermuxInstalled) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Instale o app Termux (com.termux) para conectar.")
                                        }
                                    } else if (!termuxStatus.hasRunCommandPermission) {
                                        termuxPermissionLauncher.launch(TermuxBridge.PERMISSION_RUN_COMMAND)
                                    } else {
                                        viewModel.connectAndVerifyTermux { _, msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    }
                                },
                                enabled = !termuxTesting,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("connect_termux_button")
                            ) {
                                if (termuxTesting) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Verificando Termux...")
                                } else {
                                    Icon(
                                        imageVector = NucleoIcons.Terminal,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        when {
                                            !termuxStatus.hasRunCommandPermission && termuxStatus.isTermuxInstalled ->
                                                "Conceder permissão e conectar"
                                            termuxStatus.isConnected -> "Testar conexão novamente"
                                            else -> "Conectar ao Termux"
                                        }
                                    )
                                }
                            }

                            if (termuxStatus.isTermuxInstalled && !termuxStatus.hasRunCommandPermission) {
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = { viewModel.openAppPermissionSettings() },
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .testTag("termux_permission_settings_button")
                                ) {
                                    Text("Abrir permissões do app")
                                }
                            }

                            if (termuxStatus.isConnected) {
                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Modo Agente & Tools no chat",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Habilita o prompt agêntico e execução automática das tools do Termux",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = preferences.termuxAgentEnabled,
                                        onCheckedChange = viewModel::setTermuxAgentEnabled,
                                        modifier = Modifier.testTag("termux_agent_switch")
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showToolsMarkdownDialog = true },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                            .testTag("view_tools_md_button")
                                    ) {
                                        Icon(
                                            imageVector = NucleoIcons.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ver tools.md")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.disconnectTermux()
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Termux desconectado.")
                                            }
                                        },
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                            .testTag("disconnect_termux_button")
                                    ) {
                                        Text("Desconectar")
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = { showToolsMarkdownDialog = true },
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .testTag("preview_tools_md_button")
                                ) {
                                    Text("Consultar documentação tools.md")
                                }
                            }
                        }
                    }

                    // Appearance Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Aparência",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = preferences.themeMode == mode,
                                        onClick = { viewModel.setThemeMode(mode) },
                                        label = { Text(mode.labelPtBr) },
                                        modifier = Modifier.testTag("theme_option_${mode.name.lowercase()}")
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Métricas de geração",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Mostrar tokens e velocidade (tok/s) nas respostas",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = preferences.showTokenTelemetry,
                                    onCheckedChange = viewModel::setShowTokenTelemetry,
                                    modifier = Modifier.testTag("telemetry_switch")
                                )
                            }
                        }
                    }

                    // Local Storage Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Armazenamento local (Room)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$conversationsCount conversas • $messagesCount mensagens salvas apenas no aparelho.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            OutlinedButton(
                                onClick = { showClearDialog = true },
                                enabled = conversationsCount > 0,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (conversationsCount > 0) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("clear_all_history_button")
                            ) {
                                Icon(
                                    imageVector = NucleoIcons.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Apagar histórico local")
                            }
                        }
                    }

                    // Battery Optimization Card (manual system screen only)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Desempenho e bateria",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Permite reduzir throttling e evitar pausas em gerações longas ao definir o uso de bateria como Sem restrições.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = {
                                    val opened = runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        )
                                    }.isSuccess
                                    if (!opened) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.fromParts("package", context.packageName, null)
                                                )
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("battery_optimization_button")
                            ) {
                                Icon(
                                    imageVector = NucleoIcons.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Ignorar otimização de bateria")
                            }
                        }
                    }

                    // Diagnostic Logs Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Logs de diagnóstico",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Os registros do app e da engine ik_llama.cpp são salvos automaticamente na pasta:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = logPathLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val logUri = NucleoLogger.getPublicLogUri()
                            if (logUri != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        NucleoLogger.flushNowBlocking()
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_STREAM, logUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(shareIntent, "Compartilhar log"))
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("share_diagnostics_log_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Compartilhar arquivo de log")
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Apagar histórico local?") },
            text = {
                Text("Todas as conversas e mensagens salvas no dispositivo serão removidas. Seus assistentes personalizados serão mantidos.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllConversations()
                        showClearDialog = false
                    }
                ) {
                    Text("Apagar tudo", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showToolsMarkdownDialog) {
        AlertDialog(
            onDismissRequest = { showToolsMarkdownDialog = false },
            title = { Text("tools.md — Guia de Ferramentas") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    MarkdownFormattedText(
                        markdown = toolsMarkdownText,
                        baseStyle = MaterialTheme.typography.bodySmall,
                        textColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(toolsMarkdownText))
                        showToolsMarkdownDialog = false
                        scope.launch { snackbarHostState.showSnackbar("tools.md copiado") }
                    }
                ) {
                    Text("Copiar tools.md")
                }
            },
            dismissButton = {
                TextButton(onClick = { showToolsMarkdownDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
private fun SettingsLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
