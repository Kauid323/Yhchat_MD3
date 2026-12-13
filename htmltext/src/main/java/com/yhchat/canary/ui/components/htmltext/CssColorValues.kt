package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.graphics.Color
import kotlin.math.*

/** Bounded CSS Color 4/5 subset; OKLab matrices follow CSS Color 4 sample conversions. */
internal fun parseCssColorValue(input: String, dark: Boolean = false, depth: Int = 0): Color? {
    if (input.length > 8192 || depth > 12) return null
    val s = input.trim().lowercase()
    fun rgba(r: Double, g: Double, b: Double, a: Double = 1.0): Color? =
        if (listOf(r,g,b,a).all { it.isFinite() }) Color(r.coerceIn(0.0,1.0).toFloat(),g.coerceIn(0.0,1.0).toFloat(),b.coerceIn(0.0,1.0).toFloat(),a.coerceIn(0.0,1.0).toFloat()) else null
    fun number(v: String, percentScale: Double = 1.0): Double? = if (v.endsWith('%')) v.dropLast(1).toDoubleOrNull()?.times(percentScale / 100.0) else v.toDoubleOrNull()
    fun hue(v: String): Double? = when {
        v.endsWith("deg") -> v.dropLast(3).toDoubleOrNull()
        v.endsWith("grad") -> v.dropLast(4).toDoubleOrNull()?.times(.9)
        v.endsWith("turn") -> v.dropLast(4).toDoubleOrNull()?.times(360)
        v.endsWith("rad") -> v.dropLast(3).toDoubleOrNull()?.times(180 / PI)
        else -> v.toDoubleOrNull()
    }
    if (s.startsWith('#')) {
        val hex = s.drop(1)
        if (hex.length !in setOf(3,4,6,8) || hex.any { it !in "0123456789abcdef" }) return null
        val expanded = if (hex.length <= 4) hex.flatMap { listOf(it,it) }.joinToString("") else hex
        return rgba(expanded.substring(0,2).toInt(16)/255.0, expanded.substring(2,4).toInt(16)/255.0, expanded.substring(4,6).toInt(16)/255.0,
            if (expanded.length == 8) expanded.substring(6,8).toInt(16)/255.0 else 1.0)
    }
    if ('(' !in s) return when(s) {
        "transparent" -> Color.Transparent
        "currentcolor", "inherit", "initial", "unset" -> null
        "green" -> Color(0xFF008000)
        "rebeccapurple" -> Color(0xFF663399)
        else -> runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrNull()
    }
    if (!s.endsWith(')')) return null
    val function = s.substringBefore('(')
    val body = s.substringAfter('(').dropLast(1)
    if (function == "light-dark") {
        val parts = splitCssTopLevel(body, ',')
        if (parts.size != 2) return null
        return parseCssColorValue(parts[if(dark) 1 else 0],dark,depth+1)
    }
    if (function == "color-mix") {
        val parts = splitCssTopLevel(body, ',')
        if(parts.size != 3) return null
        val space = parts[0].trim().removePrefix("in ")
        if(space !in setOf("srgb","oklab")) return null
        fun stop(raw:String):Pair<Color,Double?>? {
            val match = Regex("\\s+([+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+))%\\s*$").find(raw)
            val weight = match?.groupValues?.get(1)?.toDoubleOrNull()?.div(100)
            if(weight != null && (!weight.isFinite() || weight !in 0.0..1.0)) return null
            val color = parseCssColorValue(if(match == null) raw else raw.substring(0,match.range.first),dark,depth+1) ?: return null
            return color to weight
        }
        val left=stop(parts[1]) ?: return null; val right=stop(parts[2]) ?: return null
        val w1=left.second ?: right.second?.let { 1-it } ?: .5
        val w2=right.second ?: left.second?.let { 1-it } ?: .5
        val sum=w1+w2; if(sum<=0) return null
        val p=w1/sum; val q=w2/sum
        val alpha=left.first.alpha*p + right.first.alpha*q
        if(alpha==0.0) return Color.Transparent
        val c1=if(space=="oklab") cssSrgbToOklab(left.first) else doubleArrayOf(left.first.red.toDouble(),left.first.green.toDouble(),left.first.blue.toDouble())
        val c2=if(space=="oklab") cssSrgbToOklab(right.first) else doubleArrayOf(right.first.red.toDouble(),right.first.green.toDouble(),right.first.blue.toDouble())
        val mixed=DoubleArray(3) { (c1[it]*left.first.alpha*p+c2[it]*right.first.alpha*q)/alpha }
        val rgb=if(space=="oklab") cssOklabToSrgb(mixed[0],mixed[1],mixed[2]) else mixed
        return rgba(rgb[0],rgb[1],rgb[2],alpha*min(1.0,sum))
    }
    val slash=splitCssTopLevel(body,'/')
    if(slash.size>2) return null
    val comma=splitCssTopLevel(slash[0],',')
    val components=if(comma.size>1) comma.map { it.trim() } else slash[0].trim().split(Regex("\\s+"))
    val channels=if(components.size==4 && slash.size==1) components.take(3) else components
    if(channels.size!=3) return null
    val alpha=when { slash.size==2 -> number(slash[1].trim()); components.size==4 -> number(components[3]); else -> 1.0 } ?: return null
    return when(function) {
        "rgb","rgba" -> {
            val values=channels.map { if(it.endsWith('%')) number(it) else number(it)?.div(255) }
            if(values.any { it==null }) null else rgba(values[0]!!,values[1]!!,values[2]!!,alpha)
        }
        "hsl","hsla" -> {
            val h=hue(channels[0])?.takeIf { it.isFinite() } ?: return null
            if(!channels[1].endsWith('%') || !channels[2].endsWith('%')) return null
            val sat=number(channels[1])?.coerceIn(0.0,1.0) ?: return null
            val l=number(channels[2])?.coerceIn(0.0,1.0) ?: return null
            val c=(1-abs(2*l-1))*sat; val hp=((h%360+360)%360)/60; val x=c*(1-abs(hp%2-1)); val m=l-c/2
            val v=when(hp.toInt()) { 0->doubleArrayOf(c,x,0.0);1->doubleArrayOf(x,c,0.0);2->doubleArrayOf(0.0,c,x);3->doubleArrayOf(0.0,x,c);4->doubleArrayOf(x,0.0,c);else->doubleArrayOf(c,0.0,x) }
            rgba(v[0]+m,v[1]+m,v[2]+m,alpha)
        }
        "oklch","oklab" -> {
            val l=number(channels[0])?.coerceIn(0.0,1.0) ?: return null
            val a:Double;val b:Double
            if(function=="oklch") { val c=number(channels[1],.4)?.coerceAtLeast(0.0) ?: return null; val h=hue(channels[2]) ?: return null; a=c*cos(h*PI/180);b=c*sin(h*PI/180) }
            else { a=number(channels[1],.4) ?: return null;b=number(channels[2],.4) ?: return null }
            val rgb=cssOklabToSrgb(l,a,b);rgba(rgb[0],rgb[1],rgb[2],alpha)
        }
        else -> null
    }
}
private fun cssOklabToSrgb(l:Double,a:Double,b:Double):DoubleArray {
    val x=(l+.3963377774*a+.2158037573*b).pow(3);val y=(l-.1055613458*a-.0638541728*b).pow(3);val z=(l-.0894841775*a-1.291485548*b).pow(3)
    fun gamma(v:Double)=if(abs(v)<=.0031308) 12.92*v else sign(v)*(1.055*abs(v).pow(1/2.4)-.055)
    return doubleArrayOf(gamma(4.0767416621*x-3.3077115913*y+.2309699292*z),gamma(-1.2684380046*x+2.6097574011*y-.3413193965*z),gamma(-.0041960863*x-.7034186147*y+1.707614701*z))
}
private fun cssSrgbToOklab(c:Color):DoubleArray {
    fun linear(v:Double)=if(v<=.04045) v/12.92 else ((v+.055)/1.055).pow(2.4)
    val r=linear(c.red.toDouble());val g=linear(c.green.toDouble());val b=linear(c.blue.toDouble())
    val x=Math.cbrt(.4122214708*r+.5363325363*g+.0514459929*b);val y=Math.cbrt(.2119034982*r+.6806995451*g+.1073969566*b);val z=Math.cbrt(.0883024619*r+.2817188376*g+.6299787005*b)
    return doubleArrayOf(.2104542553*x+.793617785*y-.0040720468*z,1.9779984951*x-2.428592205*y+.4505937099*z,.0259040371*x+.7827717662*y-.808675766*z)
}
