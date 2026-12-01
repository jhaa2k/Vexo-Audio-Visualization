package com.vexo.studio.playback

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray

/** Private local playlist storage; entries are MediaStore content URIs. */
class PlaylistStore(context: Context) {
    private val prefs=context.getSharedPreferences("music_playlists",Context.MODE_PRIVATE)
    fun read(): Map<String,List<String>> = runCatching {
        val j=JSONObject(prefs.getString("lists","{}")?:"{}")
        j.keys().asSequence().associateWith{key->
            val a=j.getJSONArray(key);(0 until a.length()).map{a.getString(it)}
        }
    }.getOrDefault(emptyMap())
    fun save(name: String, uris: List<String>): Boolean {
        val clean = name.trim().take(MAX_NAME_LENGTH)
        val map = read().toMutableMap()
        if (clean.isBlank() || clean in map) return false
        map[clean] = uris.distinct()
        write(map)
        return true
    }
    fun delete(name:String){write(read().filterKeys{it!=name})}
    fun rename(old:String,new:String):Boolean{
        val clean=new.trim().take(MAX_NAME_LENGTH);val map=read().toMutableMap()
        if(clean.isBlank()||old !in map||(clean!=old&&clean in map))return false
        val tracks=map.remove(old)?:return false;map[clean]=tracks;write(map);return true
    }
    private fun write(map:Map<String,List<String>>){
        val j=JSONObject();map.forEach{(k,v)->j.put(k,JSONArray(v))}
        prefs.edit().putString("lists",j.toString()).apply()
    }
    companion object {
        const val MAX_NAME_LENGTH = 80
    }
}
