# Android stability and editor polish

Base: Surface Projection Android build `c6afd5b`. This branch does not change the Windows app, preset or project file extensions, or existing saved projects.

- **Editor navigation:** All four editor tabs are visible and labeled on phones. Other pages are available in the Studio menu and as shortcuts when the dock has room. The device journey exercises touch and accessibility separately and checks that the appropriate pane appears.
- **Landscape layout:** The preview and properties panes use the actual available window width. Compact transport keeps playback controls reachable and omits time labels when room is limited.
- **Surface Projection:** Drag corners on the projection pad or fine-tune a selected corner using numeric controls. Preview and export use the same perspective transform. Repeated projections reuse their matrices; rotating or resizing the render target recomputes them. An EGL test samples inside and outside a projected layer in portrait and landscape.
- **File cleanup:** Old app-generated staging files left by an interrupted export are reclaimed when the corresponding staging operation runs again. Active files and user media, projects, and completed exports are not cleanup targets.

## Quick manual check

1. On a phone, open Properties, switch back to Layers, then enter and exit fullscreen. Confirm the preview and all four tabs remain reachable.
2. Rotate to landscape. Open and close the inspector while audio plays, then move a Surface Projection corner.
3. Save and reopen a test project, then export a short MP4. Compare the projected corners with the live preview.
