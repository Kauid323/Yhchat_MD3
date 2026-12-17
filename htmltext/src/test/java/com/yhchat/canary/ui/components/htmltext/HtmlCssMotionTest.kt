package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlCssMotionTest {
    private fun near(expected: Float, actual: Float) = assertEquals(expected, actual, 0.001f)
    private fun declarations(vararg values: Pair<String, String>) = mapOf(*values)
    private val spin = mapOf("spin" to listOf(
        HtmlCssKeyframe(0f, declarations("transform" to "rotate(0deg)", "opacity" to "0")),
        HtmlCssKeyframe(1f, declarations("transform" to "rotate(360deg)", "opacity" to "1"))
    ))

    @Test fun transformsKeepCssOrderAndPercentageReference() {
        val first = parseHtmlCssTransform("translate(10px, 20%) scale(2)").matrix(200f, 80f, 2f)
        near(2f, first.a); near(2f, first.d); near(20f, first.tx); near(16f, first.ty)
        val reversed = parseHtmlCssTransform("scale(2) translateX(10px)").matrix(200f, 80f, 2f)
        near(40f, reversed.tx)
        val aliases = parseHtmlCssTransform("translate3d(50%, 10px, 0px) scaleX(2) scaleY(3)").matrix(200f, 80f, 2f)
        near(100f, aliases.tx); near(20f, aliases.ty); near(2f, aliases.a); near(3f, aliases.d)
        val mixed = parseHtmlCssTransform("translateX(calc(50% - 10px))").matrix(200f, 80f, 2f)
        near(80f, mixed.tx)
        val matrix = parseHtmlCssTransform("matrix(1, 2, 3, 4, 5, 6)").matrix(100f, 100f, 2f)
        near(2f, matrix.b); near(3f, matrix.c); near(10f, matrix.tx); near(12f, matrix.ty)
    }

    @Test fun matchingTransformListsPreserveCompleteRotationsAndIdentityPadding() {
        val halfway = interpolateHtmlCssTransforms(parseHtmlCssTransform("rotate(0deg)"), parseHtmlCssTransform("rotate(360deg)"), 0.5f).matrix(100f, 100f, 1f)
        near(-1f, halfway.a); near(-1f, halfway.d); near(0f, halfway.b)
        val translate = interpolateHtmlCssTransforms(parseHtmlCssTransform("none"), parseHtmlCssTransform("translate(50%, 20px) scale(3)"), 0.5f).matrix(200f, 100f, 2f)
        near(50f, translate.tx); near(20f, translate.ty); near(2f, translate.a)
        val fallback = interpolateHtmlCssTransforms(parseHtmlCssTransform("matrix(1, 0, 0, 1, 0, 0)"), parseHtmlCssTransform("translateX(100px) rotate(90deg)"), 0.5f).matrix(100f, 100f, 1f)
        near(50f, fallback.tx); near(0.707107f, fallback.a); near(0.707107f, fallback.b)
    }

    @Test fun unsupportedTransformsDoNotPartlyApplyAndOriginResolvesKeywords() {
        assertEquals(HtmlCssMatrix(), parseHtmlCssTransform("translateX(50px) perspective(100px)").matrix(100f, 100f, 1f))
        assertEquals(HtmlCssMatrix(), parseHtmlCssTransform("translateX(10)").matrix(100f, 100f, 1f))
        assertEquals(0f to 0f, htmlCssTransformOrigin("left top", 200f, 100f, 2f))
        assertEquals(200f to 100f, htmlCssTransformOrigin("bottom right", 200f, 100f, 2f))
        assertEquals(100f to 0f, htmlCssTransformOrigin("top", 200f, 100f, 2f))
        assertEquals(50f to 40f, htmlCssTransformOrigin("25% 20px", 200f, 100f, 2f))
        assertEquals(0f to 0f, htmlCssTransformOrigin("left top 10px", 200f, 100f, 2f))
    }

    @Test fun easingUsesCssCubicAndStepDefinitions() {
        near(0.8024f, parseHtmlCssEasing("ease")!!.value(0.5f))
        near(0.5f, parseHtmlCssEasing("ease-in-out")!!.value(0.5f))
        near(0.25f, parseHtmlCssEasing("steps(4, end)")!!.value(0.25f))
        near(0f, parseHtmlCssEasing("steps(4, end)")!!.value(0.24f))
        near(0.25f, parseHtmlCssEasing("steps(4, start)")!!.value(0f))
        near(1f, parseHtmlCssEasing("step-start")!!.value(0f))
        assertNull(parseHtmlCssEasing("steps(1, jump-none)"))
        assertNull(parseHtmlCssEasing("cubic-bezier(2, 0, 0, 1)"))
    }

    @Test fun animationParsesShorthandLonghandsAndRejectsUnsupportedLists() {
        val parsed = parseHtmlCssAnimation(declarations("animation" to "1.5s ease-in-out -200ms 2.5 alternate both paused pulse"))!!
        assertEquals("pulse", parsed.name)
        assertEquals(1500.0, parsed.timing.durationMs, 0.0)
        assertEquals(-200.0, parsed.timing.delayMs, 0.0)
        assertEquals(2.5, parsed.iterations, 0.0)
        assertEquals("alternate", parsed.direction); assertEquals("both", parsed.fill); assertTrue(parsed.paused)
        val override = parseHtmlCssAnimation(declarations("animation" to "spin 1s linear infinite", "animation-duration" to "2s", "animation-play-state" to "paused"))!!
        assertEquals(2000.0, override.timing.durationMs, 0.0); assertTrue(override.paused)
        assertNull(parseHtmlCssAnimation(declarations("animation" to "spin 1s, fade 2s")))
        assertNull(parseHtmlCssAnimation(declarations("animation" to "spin -1s")))
        assertNull(parseHtmlCssAnimation(declarations("animation-name" to "none")))
    }

    @Test fun animationTimelineHandlesDelayFillFractionalIterationsAndAlternation() {
        val spec = HtmlCssAnimation("spin", HtmlCssTiming(1000.0, 200.0, HtmlCssEasing.Linear), 2.5, "alternate", "both")
        near(0f, htmlCssAnimationPosition(spec, 0.0).progress!!)
        near(0.5f, htmlCssAnimationPosition(spec, 700.0).progress!!)
        near(0.75f, htmlCssAnimationPosition(spec, 1450.0).progress!!)
        near(0.5f, htmlCssAnimationPosition(spec, 2800.0).progress!!)
        assertFalse(htmlCssAnimationPosition(spec, 2800.0).active)
        val negative = spec.copy(timing = spec.timing.copy(delayMs = -500.0), direction = "reverse", fill = "none")
        near(0.5f, htmlCssAnimationPosition(negative, 0.0).progress!!)
        assertNull(htmlCssAnimationPosition(negative, 5000.0).progress)
        val noFill = spec.copy(fill = "none")
        assertNull(htmlCssAnimationPosition(noFill, 0.0).progress)
        assertTrue(htmlCssAnimationPosition(noFill, 0.0).active)
    }

    @Test fun transitionsBeginOnStyleChangesAndInterruptFromCurrentValue() {
        val controller = HtmlCssMotionController()
        fun style(alpha: String) = declarations("opacity" to alpha, "transition" to "opacity 1s linear")
        controller.update(style("1"), emptyMap())
        assertFalse(controller.sample().active)
        controller.update(style("0"), emptyMap())
        near(1f, controller.sample().opacity); assertTrue(controller.sample().active)
        controller.advance(500.0); near(0.5f, controller.sample().opacity)
        controller.update(style("1"), emptyMap())
        near(0.5f, controller.sample().opacity)
        controller.advance(500.0); near(0.75f, controller.sample().opacity)
        controller.advance(500.0); near(1f, controller.sample().opacity); assertFalse(controller.sample().active)
        controller.update(declarations("opacity" to "0"), emptyMap())
        near(0f, controller.sample().opacity); assertFalse(controller.sample().active)
    }

    @Test fun transitionsRespectNegativeDelaysAndLonghandListCycling() {
        val parsed = parseHtmlCssTransitions(declarations("transition-property" to "opacity, transform", "transition-duration" to "1s, 2s", "transition-delay" to "-200ms", "transition-timing-function" to "linear"))
        assertEquals(1000.0, parsed["opacity"]!!.durationMs, 0.0)
        assertEquals(2000.0, parsed["transform"]!!.durationMs, 0.0)
        assertEquals(-200.0, parsed["transform"]!!.delayMs, 0.0)
        val shorthandWithLonghand = parseHtmlCssTransitions(declarations("transition" to "all 1s linear -100ms", "transition-duration" to "2s"))
        assertEquals(2000.0, shorthandWithLonghand["opacity"]!!.durationMs, 0.0)
        assertEquals(-100.0, shorthandWithLonghand["transform"]!!.delayMs, 0.0)
        assertEquals(HtmlCssEasing.Linear, shorthandWithLonghand["transform"]!!.easing)
        val controller = HtmlCssMotionController()
        controller.update(declarations("opacity" to "1"), emptyMap())
        controller.update(declarations("opacity" to "0", "transition" to "opacity 1s linear -200ms"), emptyMap())
        near(0.8f, controller.sample().opacity)
        controller.advance(800.0); near(0f, controller.sample().opacity); assertFalse(controller.sample().active)
    }

    @Test fun keyframesRunNativelyAndPauseWithoutRestarting() {
        val controller = HtmlCssMotionController()
        fun style(paused: Boolean = false) = declarations("animation" to "spin 1s linear infinite", "animation-play-state" to if (paused) "paused" else "running")
        controller.update(style(), spin)
        assertTrue(controller.sample().active)
        controller.advance(500.0)
        near(0.5f, controller.sample().opacity)
        near(-1f, controller.sample().transform.matrix(100f, 100f, 1f).a)
        controller.update(style(true), spin)
        assertFalse(controller.sample().active)
        controller.advance(5000.0); near(0.5f, controller.sample().opacity)
        controller.update(style(), spin)
        controller.advance(250.0); near(0.75f, controller.sample().opacity)
        controller.finishForReducedMotion()
        near(1f, controller.sample().opacity); assertFalse(controller.sample().active)
    }

    @Test fun missingKeyframeEndpointsUseUnderlyingValuesAndNoOpAnimationsDoNotLoop() {
        val controller = HtmlCssMotionController()
        val middle = mapOf("middle" to listOf(HtmlCssKeyframe(0.5f, declarations("opacity" to "1", "transform" to "translateX(30px)"))))
        controller.update(declarations("opacity" to "0.3", "transform" to "translateX(10px)", "animation" to "middle 1s linear both"), middle)
        controller.advance(250.0)
        near(0.65f, controller.sample().opacity)
        near(20f, controller.sample().transform.matrix(100f, 100f, 1f).tx)
        controller.advance(750.0)
        near(0.3f, controller.sample().opacity); near(10f, controller.sample().transform.matrix(100f, 100f, 1f).tx)
        assertFalse(controller.sample().active)
        controller.update(declarations("animation" to "absent 1s infinite"), emptyMap())
        assertFalse(controller.sample().active)
        controller.update(declarations("animation" to "color 1s infinite"), mapOf("color" to listOf(HtmlCssKeyframe(0f, declarations("color" to "red")))))
        assertFalse(controller.sample().active)
    }

    @Test fun keyframeVariablesResolveInEachElementsComputedContext() {
        val controller = HtmlCssMotionController()
        val frames = mapOf("enter" to listOf(
            HtmlCssKeyframe(0f, declarations("opacity" to "var(--tw-enter-opacity, 0)", "transform" to "translateX(var(--tw-enter-x, -20px)) scale(var(--tw-enter-scale, .9))")),
            HtmlCssKeyframe(1f, declarations("opacity" to "1", "transform" to "translateX(0px) scale(1)"))
        ))
        controller.update(declarations("animation" to "enter 1s linear both", "--tw-enter-opacity" to ".2", "--tw-enter-x" to "-40px", "--tw-enter-scale" to ".8"), frames)
        controller.advance(500.0)
        near(.6f, controller.sample().opacity)
        val transform = controller.sample().transform.matrix(100f, 100f, 1f)
        near(-20f, transform.tx); near(.9f, transform.a)
    }
}
