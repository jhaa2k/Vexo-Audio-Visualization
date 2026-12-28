# Android creative editor update

Built from the Android stability branch. This update does not change the PC app, file extensions or project format.

## Editing

- **Properties and Assets** use adaptive section grids. Open a card for full-width controls. The Layers search field has more vertical space.
- **Precision controls:** use the minus and plus buttons for individual steps, or tap a number to enter an exact value. Discrete settings such as the FFT size still offer only supported choices. In **General & Transform → Precision Placement**, use X/Y pixels to move the layer base pivot by one pixel. Audio-driven motion and keyframes can still offset that position.
- **Surface Projection → 3D plane tools:** adjust Tilt X/Y, Roll, Size, Move X/Y and Perspective Depth. Use **Apply plane** to bake the draft into the four editable corners, or close the tools to discard the draft. **Fit** recenters a warped surface without removing the skew. This is flat-surface perspective, not mesh wrapping or motion tracking.

## Libraries and visualizer

- **App Presets** and **My Presets** stay separate. Presets are not added to the Project Library. Existing `.vex` and `.vexo` workflows remain in place.
- **Settings** uses a mixed-span category grid. Each category opens its controls at full width.
- For the continuous audio provider, signed waveforms honor mirrored and repeated segments and edge gaps. Legacy providers retain their prior mapping. Thunder Gate, Signal Tunnel, and Broken Halo use different original waveform/spectrum arrangements. The catalog still has 70 presets.

Avee Player is a reference for visible editor behavior and sound-responsive visuals. This update does not claim an exact engine clone, exact preset equivalence, or compatibility with every third-party template.
