# Vexo Studio for Windows

Extract the entire **Vexo-Windows-x64** artifact and open **Vexo.exe** inside the extracted folder. The distribution includes a Java 21 runtime.

Install a Windows FFmpeg build with H.264 (`libx264`) and AAC support for audio import and MP4 export. Add the directory containing `ffmpeg.exe` to your Windows PATH, set `VEXO_FFMPEG` to its full path, or place `ffmpeg.exe` beside `Vexo.exe`. Restart Vexo after changing environment variables.

1. Choose a template or open a native `.vex` JSON project.
2. Open a local audio file. Tracks can be up to 20 minutes long.
3. Use the layer list and canvas controls to edit the scene. Use Play and the seek bar to preview it.
4. Save the project or export an H.264/AAC MP4. Saved projects reference audio and images by their current local paths.

This desktop build supports shared audio analysis, spectrum and shape geometry, particle simulation, basic text, local still images, layer transforms, timing, and composition routing. Android-specific effects and features such as album artwork, bundled image effects, video layers, advanced blend modes, asset archives, and the full Android inspector are outside this build. Native JSON keeps their data when you save a project. Re-select media for projects that refer to an Android content URI.

## Run from source

From the repository root with JDK 21 installed:

```powershell
.\gradlew.bat -p desktop run
```

On Linux, use `bash gradlew -p desktop run`. To run an export without the GUI, build `installDist` and invoke its launcher with `--export <project.vex> <audio> <output.mp4>`.
