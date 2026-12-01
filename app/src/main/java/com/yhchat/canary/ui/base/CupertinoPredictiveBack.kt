package com.yhchat.canary.ui.base

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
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
            foreground?.takeIf { it !== page }?.release()
            foreground = page
            page?.refresh()
        }

        override fun onActivityPaused(activity: Activity) {
            val page = pages.firstOrNull { it.activity.get() === activity } ?: return
            if (foreground === page) foreground = null
            page.release()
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
            private var direction = 1f
            private var ownTranslation = 0f
            private var targetTranslation = 0f
            private var animator: ValueAnimator? = null
            private var previewDraw: Pair<View, ViewTreeObserver.OnDrawListener>? = null
            private var decoration: EdgeDecoration? = null
            private var entryPending = false
            private val finishEntry = Runnable {
                if (entryPending) {
                    clearEntryWait()
                    if (foreground === this) refresh()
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
                    if (committing) return
                    cancelAnimator()
                    direction = when {
                        animationsReversed() -> -1f
                        backEvent.swipeEdge == BackEventCompat.EDGE_LEFT -> 1f
                        backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT -> -1f
                        activity.get()?.let { slidesLeft(it) } == true -> -1f
                        else -> 1f
                    }
                    render(0f)
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (!committing) render(backEvent.progress)
                }

                override fun handleOnBackCancelled() {
                    if (!committing) settle(0f) { resetTransforms() }
                }

                override fun handleOnBackPressed() {
                    if (committing) return
                    val owner = activity.get() ?: return
                    val previous = target?.activity?.get()
                    if (!previewReady || previous == null || previous.isDestroyed || previous.isFinishing) {
                        isEnabled = false
                        resetTransforms()
                        owner.onBackPressedDispatcher.onBackPressed()
                        return
                    }
                    if (decoration == null) direction = if (slidesLeft(owner)) -1f else 1f
                    committing = true
                    settle(1f) { finishCommit(owner) }
                }
            }

            private fun finishCommit(owner: TransitionActivity) {
                // The windows were already moved; skip the platform's close animation.
                owner.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
                // Do not retain ownership of the other page's translation after it resumes.
                restoreTarget()
                target = null
                owner.finish()
            }

            fun refresh() {
                val owner = activity.get() ?: return
                if (owner.isFinishing || committing || entryPending) return
                val previous = if (animationsEnabled()) previous(this) else null
                if (previous == null) {
                    release()
                    return
                }
                if (translucent && target === previous) {
                    applyCloseTransition(owner)
                    return
                }
                release()
                committing = false
                val content = owner.findViewById<View>(android.R.id.content) ?: return
                val behind = previous.activity.get()?.findViewById<View>(android.R.id.content) ?: return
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
                        ?: ColorDrawable(Color.BLACK)
                }
                watchPreviewDraw(behind)
                translucent = owner.setTranslucent(true)
                if (!translucent) {
                    release()
                    return
                }
                owner.window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                applyCloseTransition(owner)
                behind.invalidate()
            }

            private fun applyCloseTransition(owner: TransitionActivity) {
                val left = slidesLeft(owner)
                owner.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE,
                    if (left) R.anim.cupertino_back_enter_rtl else R.anim.cupertino_back_enter,
                    if (left) R.anim.cupertino_back_exit_rtl else R.anim.cupertino_back_exit
                )
            }

            private fun watchPreviewDraw(view: View) {
                val listener = object : ViewTreeObserver.OnDrawListener {
                    override fun onDraw() {
                        // Remove listeners outside dispatchOnDraw and wait for the frame submission.
                        view.postOnAnimation {
                            if (previewDraw?.second !== this) return@postOnAnimation
                            clearPreviewDraw()
                            if (translucent && foreground === this@Page && !committing) {
                                previewReady = true
                                callback.isEnabled = true
                            }
                        }
                    }
                }
                previewDraw = view to listener
                view.viewTreeObserver.addOnDrawListener(listener)
            }

            private fun clearPreviewDraw() {
                previewDraw?.let { (view, listener) ->
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnDrawListener(listener)
                }
                previewDraw = null
            }

            private fun render(value: Float) {
                val owner = activity.get() ?: return
                val content = root ?: return
                val behind = target?.activity?.get()?.findViewById<View>(android.R.id.content) ?: return
                progress = value.coerceIn(0f, 1f)
                val width = content.width.toFloat()
                content.translationX = ownTranslation + direction * width * progress
                behind.translationX = targetTranslation - direction * behind.width / 3f * (1f - progress)
                val edge = decoration ?: EdgeDecoration().also {
                    decoration = it
                    owner.window.decorView.overlay.add(it)
                }
                edge.setBounds(0, 0, owner.window.decorView.width, owner.window.decorView.height)
                edge.update(progress, direction < 0f)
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
                decoration?.let { activity.get()?.window?.decorView?.overlay?.remove(it) }
                decoration = null
                progress = 0f
            }

            fun release() {
                callback.isEnabled = false
                previewReady = false
                clearPreviewDraw()
                cancelAnimator()
                val owner = activity.get()
                // During a committed finish, keep the outgoing page off-screen until destruction.
                if (committing && owner != null && !owner.isDestroyed) {
                    if (!owner.isFinishing) {
                        render(1f)
                        finishCommit(owner)
                    }
                    return
                }
                resetTransforms()
                if (translucent && owner != null && !owner.isDestroyed) {
                    owner.window.setBackgroundDrawable(oldWindowBackground)
                    owner.setTranslucent(false)
                    owner.clearOverrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE)
                }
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
                committing = false
                release()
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

    /** Cupertino's subtle barrier and 5%-wide leading-edge shadow; no scale or rounded card. */
    private class EdgeDecoration : Drawable() {
        private val paint = Paint()
        private var progress = 0f
        private var rtl = false
        fun update(progress: Float, rtl: Boolean) {
            this.progress = progress
            this.rtl = rtl
            invalidateSelf()
        }
        override fun draw(canvas: Canvas) {
            val width = bounds.width().toFloat()
            val height = bounds.height().toFloat()
            val edge = if (rtl) width * (1f - progress) else width * progress
            paint.shader = null
            paint.color = Color.argb((24 * (1f - progress)).toInt(), 0, 0, 0)
            canvas.drawRect(if (rtl) edge else 0f, 0f, if (rtl) width else edge, height, paint)
            val shadowWidth = width * 0.05f
            val start = if (rtl) edge + shadowWidth else edge - shadowWidth
            paint.shader = LinearGradient(start, 0f, edge, 0f, Color.TRANSPARENT, 0x04000000, Shader.TileMode.CLAMP)
            paint.alpha = 255
            canvas.drawRect(minOf(start, edge), 0f, maxOf(start, edge), height, paint)
            paint.shader = null
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Android")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
