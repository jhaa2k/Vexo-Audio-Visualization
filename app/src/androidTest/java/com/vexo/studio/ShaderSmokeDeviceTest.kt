package com.vexo.studio

import android.opengl.EGL14
import android.opengl.EGLConfig
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vexo.studio.engine.gl.GlShaderProgram
import com.vexo.studio.engine.gl.VexoShaders
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Actual driver compilation/linking, rather than source-string assertions. */
@RunWith(AndroidJUnit4::class)
class ShaderSmokeDeviceTest{
    @Test fun effectProgramsCompileAndExposeRequiredUniforms(){
        val display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        assertNotEquals(EGL14.EGL_NO_DISPLAY,display)
        assertTrue(EGL14.eglInitialize(display,IntArray(1),0,IntArray(1),0))
        var context=EGL14.EGL_NO_CONTEXT
        var surface=EGL14.EGL_NO_SURFACE
        try{
            val configs=arrayOfNulls<EGLConfig>(1)
            val count=IntArray(1)
            val attrs=intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE)
            assertTrue(EGL14.eglChooseConfig(display,attrs,0,configs,0,1,count,0))
            assertTrue(count[0]>0)
            val config=checkNotNull(configs[0])
            context=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
            assertNotEquals(EGL14.EGL_NO_CONTEXT,context)
            surface=EGL14.eglCreatePbufferSurface(display,config,intArrayOf(EGL14.EGL_WIDTH,32,EGL14.EGL_HEIGHT,32,EGL14.EGL_NONE),0)
            assertNotEquals(EGL14.EGL_NO_SURFACE,surface)
            assertTrue(EGL14.eglMakeCurrent(display,surface,surface,context))
            val cases=listOf(
                Triple(VexoShaders.TEXTURE_VERTEX,VexoShaders.IMAGE_FRAGMENT,listOf("uMaskControls","uMaskViewport")),
                Triple(VexoShaders.TEXTURE_VERTEX,VexoShaders.BLUR_FRAGMENT,listOf("uBloomExtraction","uBloom")),
                Triple(VexoShaders.TEXTURE_VERTEX,VexoShaders.MOTION_FRAGMENT,listOf("uMotionPivot","uSampleCount","uExposureMode","uEdgeMode")),
                Triple(VexoShaders.TEXTURE_VERTEX,VexoShaders.RGB_SPLIT_FRAGMENT,listOf("uChannelDisplacement","uEdgeMode","uMix")),
                Triple(VexoShaders.TEXTURE_VERTEX,VexoShaders.MIRROR_FRAGMENT,listOf("uRepeat","uFlip")),
                Triple(VexoShaders.PARTICLE_VERTEX,VexoShaders.PARTICLE_FRAGMENT,listOf("uMvp")),
                Triple(VexoShaders.COLOR_VERTEX,VexoShaders.COLOR_FRAGMENT,listOf("uOpacity"))
            )
            for((vertex,fragment,uniforms) in cases){
                val program=GlShaderProgram(vertex,fragment)
                try{
                    assertTrue(program.programId!=0)
                    for(name in uniforms)assertTrue("Missing active uniform: $name",program.uniform(name)>=0)
                }finally{program.release()}
            }
        }finally{
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface)
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context)
            EGL14.eglTerminate(display)
            EGL14.eglReleaseThread()
        }
    }
}
