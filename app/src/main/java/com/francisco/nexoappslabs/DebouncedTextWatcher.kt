package com.francisco.nexoappslabs

import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher

class DebouncedTextWatcher(
    private val delayMs: Long = 140L,
    private val onChanged: (String) -> Unit
) : TextWatcher {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingValue: String = ""
    private val emitRunnable = Runnable { onChanged(pendingValue) }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        pendingValue = s?.toString().orEmpty()
        handler.removeCallbacks(emitRunnable)
        handler.postDelayed(emitRunnable, delayMs)
    }

    override fun afterTextChanged(s: Editable?) = Unit

    fun dispose() {
        handler.removeCallbacks(emitRunnable)
    }
}
