package com.vexo.studio
import com.vexo.studio.ui.screens.InspectorSearch
import org.junit.Assert.*
import org.junit.Test
class InspectorSearchTest{
 @Test fun matchesSectionAndProperty(){
   assertTrue(InspectorSearch.matches("General & Transform","rotation"))
   assertTrue(InspectorSearch.matches("Layer timing & fades","fade out"))
   assertFalse(InspectorSearch.matches("General & Transform","particle texture"))
   assertTrue(InspectorSearch.matches("GENERAL & SPECTRUM","FFT size"))
 }
 @Test fun findsNewerCreativeControls(){
   assertTrue(InspectorSearch.matches("Bar fill & stroke","stroke color"))
   assertTrue(InspectorSearch.matches("Dynamic spectrum","gradient speed"))
   assertTrue(InspectorSearch.matches("Peak marker detail","peak thickness"))
   assertTrue(InspectorSearch.matches("Wave detail","dash count"))
   assertTrue(InspectorSearch.matches("Particle forces","turbulence"))
   assertTrue(InspectorSearch.matches("Blur parameters","bloom soft knee"))
   assertTrue(InspectorSearch.matches("Motion trail","manual zoom trail"))
   assertTrue(InspectorSearch.matches("Content & typography","font weight"))
   assertTrue(InspectorSearch.matches("Audio reactive","opacity threshold"))
   assertFalse(InspectorSearch.matches("Wave detail","bloom threshold"))
 }
}
