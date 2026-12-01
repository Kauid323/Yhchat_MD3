package com.yhchat.canary.ui.base

import androidx.activity.ComponentActivity

/** Delivers the window manager's entry completion without changing activity UI defaults. */
abstract class TransitionActivity : ComponentActivity() {
    internal var onWindowEntryComplete: (() -> Unit)? = null

    final override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        onWindowEntryComplete?.invoke()
    }
}
