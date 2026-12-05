package com.example.termux

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.util.NucleoLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class TermuxEnvironmentStatus(
    val isTermuxInstalled: Boolean = false,
    val hasRunCommandPermission: Boolean = false,
    val isConnected: Boolean = false,
    val lastTestOutput: String = "",
    val lastError: String? = null
)

data class TermuxCommandResult(
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val errorCode: Int = 0,
    val errorMessage: String = "",
    val timedOut: Boolean = false
)

class TermuxBridge(private val context: Context) {

    fun isTermuxInstalled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    TERMUX_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun hasRunCommandPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openTermuxApp(): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
        }.isSuccess
    }

    fun openAppPermissionSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    suspend fun verifyConnection(): TermuxCommandResult {
        val probeToken = "NUCLEO_TERMUX_OK"
        val result = executeShellCommand(
            command = "printf '%s\\n' '$probeToken' && pwd && uname -m",
            workdir = TERMUX_HOME,
            timeoutMs = 10_000L
        )
        return if (result.errorMessage.isBlank() && result.stdout.contains(probeToken)) {
            result.copy(success = true)
        } else if (result.timedOut) {
            result.copy(
                success = false,
                errorMessage = "O Termux não respondeu a tempo. Confirme que você executou o comando " +
                    "'allow-external-apps=true' dentro do Termux e que o Termux está em execução ou liberado em segundo plano."
            )
        } else {
            result.copy(success = false)
        }
    }

    suspend fun executeShellCommand(
        command: String,
        workdir: String = TERMUX_HOME,
        timeoutMs: Long = 25_000L
    ): TermuxCommandResult {
        if (!isTermuxInstalled()) {
            return TermuxCommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "",
                errorMessage = "Aplicativo Termux ($TERMUX_PACKAGE) não encontrado neste dispositivo."
            )
        }
        if (!hasRunCommandPermission()) {
            return TermuxCommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "",
                errorMessage = "Permissão Android '$PERMISSION_RUN_COMMAND' ainda não foi concedida."
            )
        }

        val requestId = nextRequestId.getAndIncrement()
        val deferred = CompletableDeferred<TermuxCommandResult>()
        pendingRequests[requestId] = deferred

        val wrappedCommand = buildString {
            append("export PATH=")
            append(TERMUX_BIN)
            append(":")
            append(TERMUX_BIN)
            append("/applets:\$PATH; ")
            append("export HOME=")
            append(TERMUX_HOME)
            append("; ")
            append(command)
        }

        val callbackIntent = Intent(context, TermuxResultReceiver::class.java).apply {
            setPackage(context.packageName)
            putExtra(TermuxResultReceiver.EXTRA_NUCLEO_REQUEST_ID, requestId)
        }

        val pendingIntentFlags = PendingIntent.FLAG_ONE_SHOT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestId,
            callbackIntent,
            pendingIntentFlags
        )

        val resolvedWorkdir = workdir.trim().ifBlank { TERMUX_HOME }
        val serviceIntent = Intent(ACTION_RUN_COMMAND).apply {
            component = ComponentName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE_CLASS)
            putExtra(EXTRA_COMMAND_PATH, TERMUX_BASH)
            putExtra(EXTRA_ARGUMENTS, arrayOf("-c", wrappedCommand))
            putExtra(EXTRA_WORKDIR, resolvedWorkdir)
            putExtra(EXTRA_BACKGROUND, true)
            putExtra(EXTRA_PENDING_INTENT, pendingIntent)
        }

        try {
            NucleoLogger.i("Termux", "Enviando comando req=$requestId workdir=$resolvedWorkdir")
            try {
                context.startService(serviceIntent)
            } catch (_: IllegalStateException) {
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        } catch (se: SecurityException) {
            pendingRequests.remove(requestId)
            NucleoLogger.e("Termux", "SecurityException ao iniciar RunCommandService", se)
            return TermuxCommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "",
                errorMessage = "Permissão negada pelo Android ao chamar o Termux (${se.message ?: "SecurityException"})."
            )
        } catch (t: Throwable) {
            pendingRequests.remove(requestId)
            NucleoLogger.e("Termux", "Falha ao enviar Intent para o Termux", t)
            return TermuxCommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "",
                errorMessage = "Erro ao iniciar o serviço do Termux: ${t.message ?: t::class.java.simpleName}"
            )
        }

        val completed = withTimeoutOrNull(timeoutMs) {
            deferred.await()
        }
        pendingRequests.remove(requestId)

        return completed ?: TermuxCommandResult(
            success = false,
            exitCode = -1,
            stdout = "",
            stderr = "",
            timedOut = true,
            errorMessage = "Tempo limite (${timeoutMs / 1000}s) aguardando resposta do Termux. Verifique se 'allow-external-apps=true' está ativo no ~/.termux/termux.properties."
        )
    }

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val RUN_COMMAND_SERVICE_CLASS = "com.termux.app.RunCommandService"
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        const val TERMUX_BIN = "/data/data/com.termux/files/usr/bin"
        const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"

        const val ALLOW_EXTERNAL_APPS_COMMAND =
            "mkdir -p ~/.termux && touch ~/.termux/termux.properties && sed -i '/^allow-external-apps/d' ~/.termux/termux.properties && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings"

        private val nextRequestId = AtomicInteger(1000)
        private val pendingRequests = ConcurrentHashMap<Int, CompletableDeferred<TermuxCommandResult>>()

        internal fun completePendingRequest(requestId: Int, result: TermuxCommandResult) {
            pendingRequests.remove(requestId)?.complete(result)
        }
    }
}
