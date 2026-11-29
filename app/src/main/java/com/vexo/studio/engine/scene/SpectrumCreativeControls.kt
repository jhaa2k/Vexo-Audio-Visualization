package com.vexo.studio.engine.scene

import com.vexo.studio.engine.audio.SpectrumDynamics
import com.vexo.studio.engine.gl.SpectrumGeometry
import com.vexo.studio.model.LayerConfig
import kotlin.math.abs
import kotlin.math.floor

object SpectrumCreativeControls {
    fun wrap(v:Double):Float=if(v.isFinite())(v-floor(v)).toFloat()else 0f
    /** Preserve legacy non-cycling height/amplitude colors, animate cyclic modes. */
    fun gradient(c:LayerConfig.Bars,value:Float):Float{
        val v=value.takeIf{it.isFinite()}?.coerceIn(0f,1f)?:0f
        if(!c.gradientCycle)return v
        val phase=wrap(v.toDouble()*c.gradientRepeats.coerceIn(1,8)+c.colorBlendOffset)
        return 1f-abs(2f*phase-1f)
    }
    fun resample(c:LayerConfig.Bars,input:FloatArray):FloatArray{
        if(!c.signedWaveform||!c.preserveWavePeaks||c.barCount<=0||input.isEmpty()||c.barCount==input.size)
            return SpectrumGeometry.resample(input,c.barCount)
        return FloatArray(c.barCount.coerceIn(1,512)).also{SpectrumDynamics.resampleWaveform(input,it)}
    }
    fun resetWave(c:LayerConfig.Bars)=c.copy(curveSubdivisions=1,waveCurveTension=.5f,waveSmoothJoins=true,
        waveLineGap=2.5f,waveRibbonWidth=1f,waveDashRatio=1f,waveDashCount=12,waveDashPhase=0f,waveDashSpeed=0f,preserveWavePeaks=false)
    fun resetDynamics(c:LayerConfig.Bars)=c.copy(gradientSpeed=0f,gradientCycle=false,reactiveStroke=0f,reactiveColorMix=0f)
}
