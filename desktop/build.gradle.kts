plugins {
    kotlin("jvm") version "2.2.10"
    kotlin("plugin.serialization") version "2.2.10"
    application
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

kotlin {
    jvmToolchain(21)
    sourceSets.main {
        kotlin.srcDir("../app/src/main/java/com/vexo/studio")
        kotlin.include(
            "com/vexo/desktop/**", "model/**", "engine/audio/**", "engine/scene/**",
            "engine/gl/ShapeGeometry.kt", "engine/gl/SpectrumGeometry.kt", "data/NativeVexCodec.kt"
        )
        kotlin.exclude(
            "engine/audio/SessionVisualizer.kt", "engine/audio/RealtimeFftEngine.kt",
            "engine/scene/ArtworkPaletteExtractor.kt", "engine/scene/StudioFonts.kt"
        )
    }
}

application {
    mainClass = "com.vexo.desktop.StudioKt"
}
