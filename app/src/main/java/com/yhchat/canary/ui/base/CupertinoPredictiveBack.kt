package com.yhchat.canary.ui.base

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.core.view.doOnPreDraw
import com.yhchat.canary.R
import java.lang.ref.WeakReference

/**
 * App-wide Cupertino Activity transitions, with returns driven by Android's predictive-back dispatcher.
 *
 * Cupertino reference (not an approximation using a Material scale transition):
 * https://github.com/flutter/flutter/blob/main/packages/flutter/lib/src/cupertino/route.dart
 * https://github.com/flutter/flutter/blob/main/packages/flutter/lib/src/animation/curves.dart
 * The foreground slides one width, the real previous page moves from -1/3 width to zero.
 * Drag updates are linear; settling uses Cupertino's 350ms fastEaseInToSlowEaseOut curve.
 *
 * Only the foreground Activity is translucent, using the public Activity.setTranslucent API.
 * No screenshots, reflection, synthetic edge gestures, or replacement back-stack are used.
 * Page-local BackHandlers (editors, search, pickers, etc.) register later and take precedence.
 */
private const val PREVIEW_FINISH_TIMEOUT_MS = 750L

object CupertinoPredictiveBack {
    const val PREFERENCES_NAME = "display_settings"
    const val PREFERENCE_KEY = "predictive_back_cupertino_enabled"
    const val REVERSE_PREFERENCE_KEY = "predictive_back_cupertino_reversed"
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun install(application: Application) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Policy(application).install()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private class Policy(private val application: Application) : Application.ActivityLifecycleCallbacks {
        private val preferences = application.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        private val pages = mutableListOf<Page>()
        private val taskOrder = mutableListOf<WeakReference<Activity>>()
        private var foreground: Page? = null
        private val mainHandler = Handler(Looper.getMainLooper())
        // SharedPreferences retains listeners weakly; keep this listener for the policy's lifetime.
        private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == PREFERENCE_KEY || key == REVERSE_PREFERENCE_KEY) {
                mainHandler.post { foreground?.refresh() }
            }
        }

        fun install() {
            application.registerActivityLifecycleCallbacks(this)
            preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        }

        private fun animationsEnabled(): Boolean =
            preferences.getBoolean(PREFERENCE_KEY, false) && ValueAnimator.areAnimatorsEnabled()

        private fun animationsReversed(): Boolean = preferences.getBoolean(REVERSE_PREFERENCE_KEY, false)

        private fun slidesLeft(activity: Activity): Boolean =
            animationsReversed() || activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

        private fun previous(page: Page): Page? {
            val activity = page.activity.get() ?: return null
            val index = taskOrder.indexOfFirst { it.get() === activity }
            if (index <= 0 || activity.isTaskRoot || activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return null
            // Track library Activities too, as barriers: never skip one to preview the wrong page.
            val previous = taskOrder.subList(0, index).asReversed().firstNotNullOfOrNull { reference ->
                reference.get()?.takeIf { it.taskId == activity.taskId && !it.isDestroyed && !it.isFinishing }
            } ?: return null
            return pages.firstOrNull { it.activity.get() === previous }
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) {
            taskOrder += WeakReference(activity)
            if (activity !is TransitionActivity) return
            val windowStyle = activity.obtainStyledAttributes(intArrayOf(
                android.R.attr.windowIsTranslucent, android.R.attr.windowIsFloating
            ))
            val specialWindow = try {
                windowStyle.getBoolean(0, false) || windowStyle.getBoolean(1, false)
            } finally {
                windowStyle.recycle()
            }
            if (specialWindow) return
            val page = Page(activity)
            pages += page
            // This runs during super.onCreate, before setContent and its more specific callbacks.
            activity.onBackPressedDispatcher.addCallback(activity, page.callback)
            activity.onWindowFinishRequested = page::requestButtonFinish
            if (animationsEnabled() && previous(page) != null) {
                // The opening override belongs to the Activity being launched.
                val left = slidesLeft(activity)
                activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_OPEN,
                    if (left) R.anim.cupertino_open_enter_rtl else R.anim.cupertino_open_enter,
                    if (left) R.anim.cupertino_open_exit_rtl else R.anim.cupertino_open_exit
                )
                page.deferPreviewUntilEntryEnds(activity)
            }
        }

        override fun onActivityResumed(activity: Activity) {
            // Reordering also handles bringing an existing Activity back with CLEAR_TOP/singleTop.
            taskOrder.removeAll { it.get() == null || it.get() === activity }
            taskOrder += WeakReference(activity)
            val page = pages.firstOrNull { it.activity.get() === activity }
            foreground?.takeIf { it !== page }?.release(clearPendingFinish = true)
            foreground = page
            page?.refresh()
        }

        override fun onActivityPaused(activity: Activity) {
            val page = pages.firstOrNull { it.activity.get() === activity } ?: return
            if (foreground === page) foreground = null
            page.release(clearPendingFinish = true)
        }

        override fun onActivityDestroyed(activity: Activity) {
            taskOrder.removeAll { it.get() == null || it.get() === activity }
            val page = pages.firstOrNull { it.activity.get() === activity } ?: return
            if (foreground === page) foreground = null
            page.dispose()
            pages.remove(page)
            foreground?.refresh()
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

        private inner class Page(owner: TransitionActivity) {
            val activity = WeakReference(owner)
            private var root: View? = null
            private var target: Page? = null
            private var oldContentBackground: Drawable? = null
            private var oldWindowBackground: Drawable? = null
            private var translucent = false
            private var previewReady = false
            private var committing = false
            private var progress = 0f
            private var latestGestureProgress = 0f
            private var direction = 1f
            private var ownTranslation = 0f
            private var targetTranslation = 0f
            private var animator: ValueAnimator? = null
            private var previewDraw: Pair<View, ViewTreeObserver.OnDrawListener>? = null
            private var previewFrameCommit: Pair<View, Runnable>? = null
            private var gestureActive = false
            private var closeOverrideInstalled = false
            private var entryPending = false
            private var finishAfterPreviewReady = false
            private var pendingFinishFromGesture = false
            private val finishPreviewTimeout = Runnable { finishWithoutPreviewIfPending() }
            private val finishEntry = Runnable {
                if (entryPending) {
                    clearEntryWait()
                    if (foreground === this) {
                        refresh()
                    }
                }
            }

            fun deferPreviewUntilEntryEnds(owner: TransitionActivity) {
                // Keep the outgoing window in the system's opening transition.
                entryPending = true
                owner.onWindowEntryComplete = { finishEntry.run() }
                owner.window.decorView.doOnPreDraw {
                    // An interrupted or skipped transition may not deliver completion.
                    if (entryPending) {
                        val scale = Settings.Global.getFloat(owner.contentResolver, "transition_animation_scale", 1f)
                        mainHandler.postDelayed(finishEntry, 1_000L + (500f * scale.coerceIn(0f, 20f)).toLong())
                    }
                }
            }

            private fun clearEntryWait() {
                entryPending = false
                mainHandler.removeCallbacks(finishEntry)
                activity.get()?.onWindowEntryComplete = null
            }

            val callback = object : OnBackPressedCallback(false) {
                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    if (committing || finishAfterPreviewReady) return
                    cancelAnimator()
                    latestGestureProgress = 0f
                    gestureActive = true
                    direction = when {
                        animationsReversed() -> -1f
                        backEvent.swipeEdge == BackEventCompat.EDGE_LEFT -> 1f
                        backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT -> -1f
                        activity.get()?.let { slidesLeft(it) } == true -> -1f
                        else -> 1f
                    }
                    if (previewReady) render(0f)
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (!gestureActive || committing) return
                    latestGestureProgress = backEvent.progress.coerceIn(0f, 1f)
                    if (previewReady) render(latestGestureProgress)
                }

                override fun handleOnBackCancelled() {
                    if (!gestureActive || committing) return
                    gestureActive = false
                    latestGestureProgress = 0f
                    if (previewReady) {
                        settle(0f) { resetTransforms() }
                    } else {
                        resetTransforms()
                    }
                }

                override fun handleOnBackPressed() {
                    val owner = activity.get() ?: return
                    if (!requestFinish(owner, fromGesture = gestureActive)) {
                        // This page is no longer eligible; let its normal back stack handle it.
                        release()
                        owner.onBackPressedDispatcher.onBackPressed()
                    }
                }
            }

            fun requestButtonFinish(): Boolean {
                val owner = activity.get() ?: return false
                return requestFinish(owner, fromGesture = false)
            }

            private fun requestFinish(owner: TransitionActivity, fromGesture: Boolean): Boolean {
                if (committing || finishAfterPreviewReady) return true
                if (foreground !== this || owner.isFinishing || !animationsEnabled()) return false
                if (previous(this) == null) return false
                if (!fromGesture) latestGestureProgress = 0f
                if (!previewReady || target !== previous(this)) {
                    deferFinishUntilPreviewReady(fromGesture)
                    return true
                }
                if (!fromGesture) {
                    val buttonDirection = if (slidesLeft(owner)) -1f else 1f
                    if (direction != buttonDirection) resetTransforms()
                    direction = buttonDirection
                }
                gestureActive = false
                committing = true
                settle(1f) { finishCommit(owner) }
                return true
            }

            private fun deferFinishUntilPreviewReady(fromGesture: Boolean) {
                finishAfterPreviewReady = true
                pendingFinishFromGesture = fromGesture
                gestureActive = false
                schedulePreviewFinishTimeoutIfNeeded()
            }

            private fun schedulePreviewFinishTimeoutIfNeeded() {
                if (!finishAfterPreviewReady) return
                mainHandler.removeCallbacks(finishPreviewTimeout)
                mainHandler.postDelayed(finishPreviewTimeout, PREVIEW_FINISH_TIMEOUT_MS)
            }

            private fun finishWithoutPreviewIfPending() {
                if (!finishAfterPreviewReady) return
                val owner = activity.get() ?: return
                if (foreground !== this || owner.isFinishing) return
                val fromGesture = pendingFinishFromGesture
                finishAfterPreviewReady = false
                pendingFinishFromGesture = false
                finishWithoutPreview(owner, fromGesture)
            }

            private fun finishWithoutPreview(owner: TransitionActivity, fromGesture: Boolean) {
                if (committing || owner.isFinishing) return
                val finishDirection = if (fromGesture) direction else if (slidesLeft(owner)) -1f else 1f
                clearEntryWait()
                // setTranslucent(true) only requests conversion; without a submitted preview
                // frame, moving content would expose its stationary opaque window background.
                // Restore the window first, then let WindowManager animate both real windows.
                release(keepCloseOverride = true, clearPendingFinish = true)
                applyCloseTransition(owner, left = finishDirection < 0f)
                owner.finishFromTransition()
            }

            private fun finishCommit(owner: TransitionActivity) {
                // The windows were already moved; skip the platform's close animation.
                owner.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
                // Do not retain ownership of the other page's translation after it resumes.
                restoreTarget()
                target = null
                owner.finishFromTransition()
            }

            fun refresh() {
                val owner = activity.get() ?: return
                if (owner.isFinishing || committing) return
                val previous = if (animationsEnabled()) previous(this) else null
                if (previous == null) {
                    release(clearPendingFinish = true)
                    return
                }
                applyCloseTransition(owner)
                // Even before live preview is ready, keep same-task back on the horizontal path.
                callback.isEnabled = true
                if (entryPending || (translucent && target === previous)) return
                val content = owner.findViewById<View>(android.R.id.content) ?: return
                val behind = previous.activity.get()?.findViewById<View>(android.R.id.content) ?: return
                val activeGesture = gestureActive
                val gestureProgress = latestGestureProgress
                release(keepCloseOverride = true)
                gestureActive = activeGesture
                latestGestureProgress = gestureProgress
                callback.isEnabled = true
                root = content
                target = previous
                ownTranslation = content.translationX
                targetTranslation = behind.translationX
                oldContentBackground = content.background
                oldWindowBackground = owner.window.decorView.background
                // Move the opaque window background into the translated content so the revealed
                // region really shows the previous Activity, including after process restoration.
                if (oldContentBackground == null) {
                    content.background = oldWindowBackground?.constantState
                        ?.newDrawable(owner.resources, owner.theme)?.mutate()
                        ?: owner.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)).let { colors ->
                            try {
                                ColorDrawable(colors.getColor(0, Color.WHITE))
                            } finally {
                                colors.recycle()
                            }
                        }
                }
                watchPreviewDraw(behind)
                translucent = owner.setTranslucent(true)
                if (!translucent) {
                    release(keepCloseOverride = true)
                    gestureActive = activeGesture
                    latestGestureProgress = gestureProgress
                    callback.isEnabled = true
                    return
                }
                owner.window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                behind.invalidate()
            }

            private fun applyCloseTransition(owner: TransitionActivity, left: Boolean = slidesLeft(owner)) {
                closeOverrideInstalled = true
                owner.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE,
                    if (left) R.anim.cupertino_back_enter_rtl else R.anim.cupertino_back_enter,
                    if (left) R.anim.cupertino_back_exit_rtl else R.anim.cupertino_back_exit
                )
            }

            private fun watchPreviewDraw(view: View) {
                val listener = object : ViewTreeObserver.OnDrawListener {
                    private var frameScheduled = false

                    override fun onDraw() {
                        if (frameScheduled) return
                        frameScheduled = true
                        val frameReady = Runnable {
                            // Frame commit can be dispatched off the UI thread. Recheck ownership
                            // on main so an abandoned preview cannot restart after pause/timeout.
                            view.post {
                                if (previewDraw?.second !== this) return@post
                                clearPreviewDraw()
                                if (translucent && foreground === this@Page && !committing) {
                                    previewReady = true
                                    if (gestureActive || (finishAfterPreviewReady && pendingFinishFromGesture)) {
                                        render(latestGestureProgress)
                                    }
                                    if (finishAfterPreviewReady) {
                                        val owner = activity.get()
                                        if (owner != null && !owner.isFinishing) {
                                            val fromGesture = pendingFinishFromGesture
                                            finishAfterPreviewReady = false
                                            pendingFinishFromGesture = false
                                            mainHandler.removeCallbacks(finishPreviewTimeout)
                                            requestFinish(owner, fromGesture)
                                        }
                                    }
                                }
                            }
                        }
                        val observer = view.viewTreeObserver
                        if (view.isAttachedToWindow && view.isHardwareAccelerated && observer.isAlive) {
                            // OnDraw precedes submission; a next-vsync callback alone does not
                            // prove the previous Activity's surface is available to the compositor.
                            previewFrameCommit = view to frameReady
                            observer.registerFrameCommitCallback(frameReady)
                            view.postInvalidateOnAnimation()
                        } else {
                            // Frame commit callbacks are unsupported with software rendering.
                            view.postOnAnimation { view.postOnAnimation(frameReady) }
                        }
                    }
                }
                previewDraw = view to listener
                view.viewTreeObserver.addOnDrawListener(listener)
            }

            private fun clearPreviewDraw() {
                previewFrameCommit?.let { (view, callback) ->
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.unregisterFrameCommitCallback(callback)
                }
                previewFrameCommit = null
                previewDraw?.let { (view, listener) ->
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnDrawListener(listener)
                }
                previewDraw = null
            }

            private fun render(value: Float) {
                val content = root ?: return
                progress = value.coerceIn(0f, 1f)
                content.translationX = ownTranslation + direction * content.width * progress
                target?.activity?.get()?.findViewById<View>(android.R.id.content)?.let { behind ->
                    behind.translationX = targetTranslation - direction * behind.width / 3f * (1f - progress)
                }
            }

            private fun settle(destination: Float, onEnd: () -> Unit) {
                cancelAnimator()
                if (progress == destination || !ValueAnimator.areAnimatorsEnabled()) {
                    render(destination)
                    onEnd()
                    return
                }
                val transition = ValueAnimator.ofFloat(progress, destination).apply {
                    duration = 350L
                    interpolator = settleInterpolator
                    addUpdateListener { render(it.animatedValue as Float) }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            animator = null
                            onEnd()
                        }
                    })
                }
                animator = transition
                transition.start()
            }

            private fun cancelAnimator() {
                animator?.let {
                    it.removeAllListeners()
                    it.cancel()
                }
                animator = null
            }

            private fun restoreTarget() {
                target?.activity?.get()?.findViewById<View>(android.R.id.content)?.translationX = targetTranslation
            }

            private fun resetTransforms() {
                root?.translationX = ownTranslation
                restoreTarget()
                gestureActive = false
                progress = 0f
                latestGestureProgress = 0f
            }

            private fun clearPendingFinishRequest() {
                mainHandler.removeCallbacks(finishPreviewTimeout)
                finishAfterPreviewReady = false
                pendingFinishFromGesture = false
            }

            fun release(
                keepCloseOverride: Boolean = false,
                destroying: Boolean = false,
                clearPendingFinish: Boolean = false
            ) {
                callback.isEnabled = false
                if (clearPendingFinish) clearPendingFinishRequest()
                previewReady = false
                clearPreviewDraw()
                cancelAnimator()
                val owner = activity.get()
                if (!destroying && owner != null && !owner.isDestroyed) {
                    // WindowManager still needs the selected close animation and window state.
                    if (owner.isFinishing) return
                    if (committing) {
                        render(1f)
                        finishCommit(owner)
                        return
                    }
                }
                resetTransforms()
                if (!destroying && owner != null && !owner.isDestroyed) {
                    if (translucent) {
                        owner.window.setBackgroundDrawable(oldWindowBackground)
                        owner.setTranslucent(false)
                    }
                    if (closeOverrideInstalled && !keepCloseOverride) {
                        owner.clearOverrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE)
                    }
                }
                if (!keepCloseOverride) closeOverrideInstalled = false
                root?.background = oldContentBackground
                translucent = false
                root = null
                target = null
                oldContentBackground = null
                oldWindowBackground = null
                committing = false
            }

            fun dispose() {
                clearEntryWait()
                mainHandler.removeCallbacks(finishPreviewTimeout)
                finishAfterPreviewReady = false
                pendingFinishFromGesture = false
                activity.get()?.onWindowFinishRequested = null
                release(destroying = true)
                callback.remove()
            }
        }
    }

    /** The same two joined cubics as Flutter Curves.fastEaseInToSlowEaseOut. */
    private val settleInterpolator by lazy {
        PathInterpolator(Path().apply {
            moveTo(0f, 0f)
            cubicTo(0.056f, 0.024f, 0.108f, 0.3085f, 0.198f, 0.541f)
            cubicTo(0.3655f, 1f, 0.5465f, 0.989f, 1f, 1f)
        })
    }
}
