package com.vexo.studio.engine.audio

import kotlin.math.floor
import kotlin.math.sqrt

/** Continuous spectrum sampling. Integrate the piecewise-linear FFT magnitude curve
 * over the requested band instead of giving every overlapping integer bin full weight. */
internal object ContinuousSpectrum {
    fun band(bins:FloatArray,low:Float,high:Float,rms:Boolean):Float {
        if(bins.size<2||!low.isFinite()||!high.isFinite())return 0f
        val last=bins.lastIndex.toFloat()
        val start=low.coerceIn(1f,last)
        val end=high.coerceIn(start,last)
        fun value(index:Int)=bins[index].takeIf{it.isFinite()}?.coerceAtLeast(0f)?:0f
        fun sample(x:Float):Float {
            val index=x.toInt().coerceIn(1,bins.lastIndex)
            val a=value(index)
            val b=value((index+1).coerceAtMost(bins.lastIndex))
            return a+(b-a)*(x-index)
        }
        if(end-start<.0001f)return sample(start)
        var x=start
        var a=sample(x)
        var area=0.0
        var energy=0.0
        var peak=a
        while(x<end){
            val next=minOf(end,floor(x)+1f)
            if(next<=x)break
            val b=sample(next)
            val width=(next-x).toDouble()
            area+=(a.toDouble()+b)*.5*width
            energy+=(a.toDouble()*a+a.toDouble()*b+b.toDouble()*b)/3.0*width
            peak=maxOf(peak,b)
            x=next
            a=b
        }
        val span=(end-start).toDouble()
        return if(rms)sqrt(energy/span).toFloat() else peak*.65f+(area/span).toFloat()*.35f
    }

    /** Map every output slot even when the count is not divisible by repeat/mirror. */
    fun sourceIndex(slot:Int,active:Int,unique:Int,repeat:Int,mirror:Boolean):Int {
        if(active<=1||unique<=1)return 0
        val half=if(mirror)(active+1)/2 else active
        val folded=if(mirror)minOf(slot,active-1-slot) else slot
        val cycle=((folded.coerceIn(0,half-1).toLong()*repeat.coerceAtLeast(1)*unique)/half)
        return (cycle%unique).toInt()
    }
}
