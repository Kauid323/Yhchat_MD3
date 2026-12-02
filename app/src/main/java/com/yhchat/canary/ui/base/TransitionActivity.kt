package com.yhchat.canary.ui.base

import androidx.activity.ComponentActivity

/** Shares Activity window transition hooks without changing UI defaults. */
abstract class TransitionActivity : ComponentActivity() {
    internal var onWindowEntryComplete: (() -> Unit)? = null
    internal var onWindowFinishRequested: (() -> Boolean)? = null
    private var bypassFinishAnimation = false

    override fun finish() {
        if (bypassFinishAnimation || onWindowFinishRequested?.invoke() != true) {
            super.finish()
        }
    }

    internal fun finishFromTransition() {
        bypassFinishAnimation = true
        try {
            // Preserve subclass finish overrides, such as setting a video playback result.
            finish()
        } finally {
            bypassFinishAnimation = false
        }
    }

    final override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        onWindowEntryComplete?.invoke()
    }
}
