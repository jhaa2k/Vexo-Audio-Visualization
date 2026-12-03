package com.vexo.studio.ui.components

import kotlin.math.round

/** Shared numeric and gesture input policy. Never send NaN/Infinity to the renderer. */
object SliderValuePolicy {
    fun safe(value:Float,min:Float,max:Float,default:Float):Float =
        (value.takeIf{it.isFinite()}?:default.takeIf{it.isFinite()}?:min).coerceIn(min,max)
    fun parse(text:String):Float?=text.trim().replace(',','.').toFloatOrNull()?.takeIf{it.isFinite()}
    fun inputStep(step: Float): Float = when {
        step >= 1f && step % 1f == 0f -> 1f
        step > 0f -> minOf(.1f, step)
        else -> .1f
    }

    fun format(value: Float, step: Float): String {
        val decimal = value.toString().toBigDecimal().stripTrailingZeros()
        val minimumDecimals = step.toString().toBigDecimal().stripTrailingZeros().scale().coerceAtLeast(0)
        return decimal.setScale(maxOf(decimal.scale(), minimumDecimals, 0)).toPlainString()
    }

    fun nudge(value: Float, step: Float, direction: Int, min: Float, max: Float): Float {
        val decimal = value.toString().toBigDecimal()
        val delta = step.toString().toBigDecimal() * direction.toBigDecimal()
        return (decimal + delta).toFloat().coerceIn(min, max)
    }

    fun quantize(raw:Float,min:Float,max:Float,step:Float,default:Float):Float{
        val value=safe(raw,min,max,default)
        if(value==min||value==max||!step.isFinite()||step<=0f)return value
        val units=round((value.toDouble()-min.toDouble())/step.toDouble())
        return (min.toDouble()+units*step).toFloat().coerceIn(min,max)
    }
}
