// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Tells [onTyped] about every key of Android's keyboard that reaches a field in [content]. The keyboard is a window
 * of another app, so its touches never pass the launcher: without this, somebody typing a long password counts as
 * away, and the idle time puts the rest screen over the field. What was typed is not looked at.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TypingCounts(onTyped: () -> Unit, content: @Composable () -> Unit) {
    val typed by rememberUpdatedState(onTyped)
    val interceptor = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(
                PlatformTextInputMethodRequest { info -> Telling(request.createInputConnection(info)) { typed() } },
            )
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}

private class Telling(target: InputConnection, private val tell: () -> Unit) : InputConnectionWrapper(target, false) {
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        tell()
        return super.commitText(text, newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        tell()
        return super.setComposingText(text, newCursorPosition)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        tell()
        return super.deleteSurroundingText(beforeLength, afterLength)
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        tell()
        return super.sendKeyEvent(event)
    }
}
