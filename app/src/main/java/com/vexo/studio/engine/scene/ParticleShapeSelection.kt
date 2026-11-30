package com.vexo.studio.engine.scene

import com.vexo.studio.model.ParticleShape
import kotlin.math.PI

/** Sprite choice uses the existing per-particle spawn phase: no extra RNG
 * calls, no per-frame flicker, and legacy seeded motion is unchanged. */
object ParticleShapeSelection {
    val shapes=ParticleShape.entries.filter{it!=ParticleShape.TEXTURE&&it!=ParticleShape.RANDOM}
    const val COLUMNS=4
    const val CELL=128
    const val SIZE=COLUMNS*CELL
    fun index(shape:ParticleShape,phase:Float):Int {
        if(shape==ParticleShape.RANDOM){
            val p=phase.takeIf{it.isFinite()}?:0f
            return (p/(2f*PI.toFloat())*shapes.size).toInt().coerceIn(0,shapes.lastIndex)
        }
        return shapes.indexOf(shape)
    }
    // Half-texel inset plus transparent gutters in the atlas avoid cross-cell bleed.
    fun uv(index:Int):FloatArray {
        require(index in shapes.indices)
        val u0=(index%COLUMNS*CELL+.5f)/SIZE
        val v0=(index/COLUMNS*CELL+.5f)/SIZE
        val u1=(index%COLUMNS*CELL+CELL-.5f)/SIZE
        val v1=(index/COLUMNS*CELL+CELL-.5f)/SIZE
        return floatArrayOf(u0,v0,u1,v0,u0,v1,u0,v1,u1,v0,u1,v1)
    }
    fun rotation(phase:Float,age:Float,random:Boolean,spin:Float):Float {
        val p=if(random)phase.takeIf{it.isFinite()}?:0f else 0f
        val t=age.takeIf{it.isFinite()}?.coerceAtLeast(0f)?:0f
        val rate=spin.takeIf{it.isFinite()}?.coerceIn(-720f,720f)?:0f
        return p+((t.toDouble()*rate)%360.0).toFloat()*PI.toFloat()/180f
    }
}
