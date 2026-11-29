package com.vexo.studio

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vexo.studio.engine.gl.*
import com.vexo.studio.engine.scene.PresetPreviewData
import com.vexo.studio.model.StudioSceneCatalog
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogRenderDeviceTest{
    @Test fun all70NativePresetsRenderWithoutGlErrors(){
        val display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        assertTrue(EGL14.eglInitialize(display,IntArray(1),0,IntArray(1),0))
        var context=EGL14.EGL_NO_CONTEXT
        var surface=EGL14.EGL_NO_SURFACE
        var renderer:VexoGlRenderer?=null
        val w=256;val h=144
        try{
            val configs=arrayOfNulls<EGLConfig>(1);val n=IntArray(1)
            val attrs=intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE)
            assertTrue(EGL14.eglChooseConfig(display,attrs,0,configs,0,1,n,0));assertTrue(n[0]>0)
            val config=checkNotNull(configs[0])
            context=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
            surface=EGL14.eglCreatePbufferSurface(display,config,intArrayOf(EGL14.EGL_WIDTH,w,EGL14.EGL_HEIGHT,h,EGL14.EGL_NONE),0)
            assertTrue(EGL14.eglMakeCurrent(display,surface,surface,context))
            val r=VexoGlRenderer(InstrumentationRegistry.getInstrumentation().targetContext,isExportRenderer=true,highResolutionTextures=false)
            renderer=r
            r.initGlResources()
            val pixels=ByteBuffer.allocateDirect(w*h*4)
            val all=StudioSceneCatalog.all()
            assertEquals(70,all.size)
            for(p in all){
                val snapshot=RenderSceneSnapshot(p,p.audioProviders.associate{it.index to PresetPreviewData.sample(it,.12f)},
                    TrackMetadataSnapshot(title="DEMO TRACK",artist="VEXO STUDIO",positionMs=120,durationMs=10000),true,.12f,.12f)
                r.renderScene(snapshot,1f/30f,w,h)
                assertEquals(p.name,GLES20.GL_NO_ERROR,GLES20.glGetError())
                pixels.position(0)
                GLES20.glReadPixels(0,0,w,h,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,pixels)
                assertEquals(p.name,GLES20.GL_NO_ERROR,GLES20.glGetError())
                val first=(0..2).map{pixels.get(it).toInt() and 255}
                var varied=false
                for(i in 0 until w*h){
                    if((0..2).any{k->kotlin.math.abs((pixels.get(i*4+k).toInt() and 255)-first[k])>8}){varied=true;break}
                }
                assertTrue(p.name+": flat rendered frame",varied)
            }
        }finally{
            renderer?.releaseGlResources()
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface)
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context)
            EGL14.eglTerminate(display);EGL14.eglReleaseThread()
        }
    }
}
