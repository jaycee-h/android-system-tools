package com.pagnchanak.systemtools.tools.shell

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/**
 * Owns the root terminal. It is a real terminal on a pseudo-terminal (Termux's
 * terminal emulator), running `su` when available, so interactive programs,
 * colors, Ctrl-C and `cd` all behave like Termux. The session lives as long as
 * the screen's back-stack entry, so rotating or leaving the keyboard keeps it.
 */
class ShellViewModel(application: Application) : AndroidViewModel(application) {

    /** The on-screen view currently showing [session] (null while the screen is away). */
    var view: TerminalView? = null

    /** Sticky modifiers from the extra-keys row; cleared after one key. */
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)

    /** True once the shell process has exited. */
    var finished by mutableStateOf(false)
        private set

    private var textSizeSp = DEFAULT_TEXT_SP

    private val clipboard get() = getApplication<Application>().getSystemService(ClipboardManager::class.java)

    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            view?.onScreenUpdated()
        }

        override fun onTitleChanged(changedSession: TerminalSession) {}

        override fun onSessionFinished(finishedSession: TerminalSession) {
            if (finishedSession === session) finished = true
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            if (text != null) clipboard.setPrimaryClip(ClipData.newPlainText("terminal", text))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) = paste()

        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {}
        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun getTerminalCursorStyle(): Int? = null

        override fun logError(tag: String?, message: String?) { Log.e(tag, message.orEmpty()) }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message.orEmpty()) }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag, message.orEmpty()) }
        override fun logDebug(tag: String?, message: String?) { Log.d(tag, message.orEmpty()) }
        override fun logVerbose(tag: String?, message: String?) { Log.v(tag, message.orEmpty()) }
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message.orEmpty(), e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "terminal error", e) }
    }

    val viewClient = object : TerminalViewClient {
        override fun onScale(scale: Float): Float {
            if (scale < 0.9f || scale > 1.1f) {
                changeTextSize(increase = scale > 1f)
                return 1.0f
            }
            return scale
        }

        override fun onSingleTapUp(e: MotionEvent?) {
            val v = view ?: return
            v.requestFocus()
            getApplication<Application>().getSystemService(InputMethodManager::class.java)?.showSoftInput(v, 0)
        }

        override fun shouldBackButtonBeMappedToEscape() = false
        override fun shouldEnforceCharBasedInput() = true
        override fun shouldUseCtrlSpaceWorkaround() = false
        override fun isTerminalViewSelected() = true
        override fun copyModeChanged(copyMode: Boolean) {}

        override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false
        override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
        // false: let the view start text selection (long-press, then copy/paste).
        override fun onLongPress(event: MotionEvent?) = false

        override fun readControlKey() = ctrl
        override fun readAltKey() = alt
        override fun readShiftKey() = false
        override fun readFnKey() = false

        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean {
            // The view has already read the sticky modifiers for this key; clear
            // them once it has finished handling it.
            if (ctrl || alt) view?.post { ctrl = false; alt = false }
            return false
        }

        override fun onEmulatorSet() {}

        override fun logError(tag: String?, message: String?) { Log.e(tag, message.orEmpty()) }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message.orEmpty()) }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag, message.orEmpty()) }
        override fun logDebug(tag: String?, message: String?) { Log.d(tag, message.orEmpty()) }
        override fun logVerbose(tag: String?, message: String?) { Log.v(tag, message.orEmpty()) }
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message.orEmpty(), e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "terminal error", e) }
    }

    var session by mutableStateOf(newSession())
        private set

    private fun newSession(): TerminalSession {
        val env = arrayOf(
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=en_US.UTF-8",
            "HOME=/data/local/tmp",
            "TMPDIR=/data/local/tmp",
            "ANDROID_ROOT=/system",
            "ANDROID_DATA=/data",
            "PATH=/system/bin:/system/xbin:/product/bin:/system_ext/bin:/vendor/bin:" +
                "/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk",
        )
        // Root shell when `su` exists, otherwise a plain shell so the screen still works.
        val script = "if command -v su >/dev/null 2>&1; then exec su; " +
            "else echo 'su not found: plain (non-root) shell'; exec sh; fi"
        return TerminalSession("/system/bin/sh", "/", arrayOf("-c", script), env, TRANSCRIPT_ROWS, sessionClient)
    }

    /** Starts a fresh shell, replacing the current one. */
    fun restart() {
        session.finishIfRunning()
        finished = false
        ctrl = false
        alt = false
        session = newSession()
    }

    fun applyTextSize(v: TerminalView) {
        v.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp.toFloat(), v.resources.displayMetrics).toInt())
    }

    private fun changeTextSize(increase: Boolean) {
        textSizeSp = (textSizeSp + if (increase) 1 else -1).coerceIn(MIN_TEXT_SP, MAX_TEXT_SP)
        view?.let { applyTextSize(it) }
    }

    fun paste() {
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(getApplication())?.toString()
        if (!text.isNullOrEmpty()) session.emulator?.paste(text)
    }

    /** A special key (Esc, Tab, arrows...) from the extra-keys row. */
    fun key(keyCode: Int) {
        view?.handleKeyCode(keyCode, 0)
        view?.post { ctrl = false; alt = false }
        view?.requestFocus()
    }

    /** A literal character from the extra-keys row; honors sticky Ctrl/Alt. */
    fun char(c: Char) {
        view?.inputCodePoint(c.code, false, false)
        view?.requestFocus()
    }

    override fun onCleared() {
        session.finishIfRunning()
    }

    private companion object {
        const val DEFAULT_TEXT_SP = 14
        const val MIN_TEXT_SP = 8
        const val MAX_TEXT_SP = 32
        const val TRANSCRIPT_ROWS = 5000
    }
}
