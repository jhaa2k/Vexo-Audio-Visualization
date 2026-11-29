package com.vexo.studio.engine.audio

import com.vexo.studio.model.*
import kotlin.math.*

/** Positive log spectral flux: independent of output bar mapping, repeat and mirror. */
class SpectralOnsetDetector{
    private var previous=FloatArray(0)
    private var initialized=false
    private var baseline=0f
    private var cooldown=0f
    fun reset(){previous.fill(0f);initialized=false;baseline=0f;cooldown=0f}
    fun update(bins:FloatArray,hzPerBin:Float,dtMs:Float,c:AudioProviderConfig):Boolean{
        if(bins.size<2||!hzPerBin.isFinite()||hzPerBin<=0f){reset();return false}
        if(previous.size!=bins.size){previous=FloatArray(bins.size);reset()}
        val dt=AudioResponseTools.safe(dtMs,16.67f,1f,250f)
        val bias=AudioResponseTools.safe(c.onsetBassBias,.65f,0f,1f)
        val floor=AudioResponseTools.safe(c.onsetNoiseFloor,.015f,0f,.2f)
        val sens=AudioResponseTools.safe(c.beatSensitivity,1.2f,.1f,4f)
        var flux=0.0;var weights=0.0;var peak=0f
        for(i in 1 until bins.size){
            val hz=i*hzPerBin
            val v=AudioResponseTools.safe(bins[i],0f,0f,2f)
            val log=ln(1f+v*12f)
            if(hz in 20f..8000f){
                val weight=if(hz<=250f)1f+bias*5f else 1f-bias*.8f
                flux+=maxOf(0f,log-previous[i])*weight
                weights+=weight
                peak=maxOf(peak,v)
            }
            previous[i]=log
        }
        val score=(flux/weights.coerceAtLeast(1.0)).toFloat()
        if(!initialized){initialized=true;baseline=0f;return false}
        cooldown=(cooldown-dt).coerceAtLeast(0f)
        val threshold=maxOf(.0015f,baseline*AudioResponseTools.safe(c.onsetThresholdRatio,2.1f,1f,5f))/sens
        val fire=cooldown<=0f&&peak>=floor&&score>threshold
        if(fire)cooldown=c.beatCooldownMs.coerceIn(40,300).toFloat()
        baseline+=(score-baseline)*(1f-exp(-dt/AudioResponseTools.safe(c.onsetBaselineMs,320f,80f,1500f)))
        return fire
    }
}
object AudioResponseTools{
    fun safe(v:Float,d:Float,lo:Float,hi:Float)=(v.takeIf{it.isFinite()}?:d).coerceIn(lo,hi)
    fun frequencyGain(hz:Float,c:AudioProviderConfig):Float{
        val f=safe(hz,250f,0f,100000f)
        val bass=(1f-(f-80f)/420f).coerceIn(0f,1f)
        val treble=((f-2500f)/3500f).coerceIn(0f,1f)
        val mid=1f-bass-treble
        return 1f+(safe(c.bassBoost,1f,.5f,3f)-1f)*bass+
            (safe(c.midBoost,1f,.5f,3f)-1f)*mid+(safe(c.trebleBoost,1f,.5f,3f)-1f)*treble
    }
    fun followBand(previous:Float,target:Float,dtMs:Float,c:AudioProviderConfig):Float{
        val dt=safe(dtMs,16.6667f,1f,250f)
        val time=safe(if(target>=previous)c.bandAttackMs else c.bandReleaseMs,0f,0f,600f)
        val retention=if(time<=0f).4f.pow(dt/16.6667f)else exp(-dt/time)
        return previous*retention+target*(1f-retention)
    }
    fun mapAmplitude(amplitude:Float,hz:Float,c:AudioProviderConfig):Float{
        val a=safe(amplitude,0f,0f,4f)
        val floor=safe(c.spectrumNoiseFloor,0f,0f,.2f)
        val v=maxOf(0f,a-floor)*frequencyGain(hz,c)
        val curve=safe(c.spectrumCompression,1f,.5f,2f)
        return ln(1.0+v*12.0).toFloat().pow(curve)*safe(c.outputMultiplier,4f,0f,100f)
    }
}
enum class AudioResponseStyle(val label:String){
    BALANCED("Balanced"), PUNCH("Bass punch"), SMOOTH("Smooth flow"), DETAIL("Treble detail"), QUIET("Quiet tracks");
    fun apply(c:AudioProviderConfig):AudioProviderConfig{
        val base=c.copy(adaptiveBeat=true,transientBeat=true,onsetMode=AudioOnsetMode.SPECTRAL_FLUX,enhancedBands=true,
            onsetBassBias=.65f,onsetNoiseFloor=.015f,spectrumNoiseFloor=0f,spectrumCompression=1f,bassBoost=1f,midBoost=1f,trebleBoost=1f,onsetBaselineMs=320f,onsetThresholdRatio=2.1f,bandAttackMs=0f,bandReleaseMs=0f,
            attackMs=8f,releaseMs=75f,preSmooth=.2f,smooth=.8f,beatSensitivity=1.2f,bandResponseGain=1f)
        return when(this){
            BALANCED->base
            PUNCH->base.copy(bassBoost=1.8f,onsetBassBias=.9f,attackMs=4f,releaseMs=48f,beatSensitivity=1.5f,bandAttackMs=5f,bandReleaseMs=65f)
            SMOOTH->base.copy(attackMs=20f,releaseMs=180f,preSmooth=.55f,smooth=.65f,spectrumCompression=.85f,bandAttackMs=40f,bandReleaseMs=180f)
            DETAIL->base.copy(bassBoost=.8f,trebleBoost=1.5f,onsetBassBias=.15f,attackMs=5f,releaseMs=55f,spectrumCompression=.85f)
            QUIET->base.copy(onsetNoiseFloor=.005f,beatSensitivity=1.8f,bandResponseGain=1.5f,spectrumCompression=.65f)
        }
    }
}
