package com.example.termux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.example.util.NucleoLogger

class TermuxResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val requestId = intent.getIntExtra(EXTRA_NUCLEO_REQUEST_ID, -1)
        if (requestId < 0) return

        val bundle: Bundle? =
            intent.getBundleExtra("result")
                ?: intent.getBundleExtra("com.termux.app.plugin_result_bundle")
                ?: intent.getBundleExtra("com.termux.plugin_result_bundle")
                ?: intent.extras

        val stdout = bundle?.getString("stdout")
            ?: bundle?.getString("termux.plugin.result.stdout")
            ?: ""
        val stderr = bundle?.getString("stderr")
            ?: bundle?.getString("termux.plugin.result.stderr")
            ?: ""
        val exitCode = when {
            bundle == null -> -1
            bundle.containsKey("exitCode") -> bundle.getInt("exitCode", -1)
            bundle.containsKey("exit_code") -> bundle.getInt("exit_code", -1)
            bundle.containsKey("termux.plugin.result.exit_code") ->
                bundle.getInt("termux.plugin.result.exit_code", -1)
            else -> 0
        }
        val errCode = bundle?.getInt("err", 0) ?: 0
        val errMsg = bundle?.getString("errmsg")?.trim().orEmpty()

        NucleoLogger.i(
            "Termux",
            "Resultado recebido req=$requestId exitCode=$exitCode err=$errCode stdoutLen=${stdout.length} stderrLen=${stderr.length}"
        )

        val result = TermuxCommandResult(
            success = errCode == 0 && exitCode == 0 && errMsg.isEmpty(),
            exitCode = exitCode,
            stdout = stdout.trimEnd(),
            stderr = stderr.trimEnd(),
            errorCode = errCode,
            errorMessage = errMsg
        )
        TermuxBridge.completePendingRequest(requestId, result)
    }

    companion object {
        const val EXTRA_NUCLEO_REQUEST_ID = "com.example.termux.NUCLEO_REQUEST_ID"
    }
}
