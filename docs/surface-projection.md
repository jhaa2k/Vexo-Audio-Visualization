# Android Surface Projection

1. Put the wall, floor, screen or other flat-faced object on a background layer.
2. In Layers, turn on Multi-select and select the layers to place on it. In Actions, choose **Create Surface Projection**. Consecutive unlocked normal-alpha layers are wrapped in one layer, with the original layers and animations still editable in its source composition.
3. In Properties, use **Surface Projection / 3D Perspective**. Start with **Wall** or **Floor**, pick a corner and adjust **Corner X/Y** to match the face. The live preview follows the edits.
4. Use **Apply Perspective to Layers** instead if the layers are nonconsecutive or their blending against intervening layers needs to remain separate.

This is a four-point planar projection, not mesh wrapping, tracking or automatic scene detection. Native project/preset serialization keeps the corner settings. Existing documents default to no projection. Preview and MP4 export use the same renderer.
