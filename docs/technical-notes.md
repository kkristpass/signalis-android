# Technical notes

Things learned on the way that can help other Unity projects on Android.

## Vulkan: a depth-only texture in SetTargetBuffers crashes the Mali driver

Unity 2020.3, Mali-G715. Passing the `colorBuffer` of a `RenderTextureFormat.Depth` texture as one of several targets works on Direct3D 11,
which treats it as an empty target. On Vulkan it becomes a render pass attachment with `VK_FORMAT_UNDEFINED`. The driver then crashes with a
null pointer inside `libGLES_mali.so`, without a Unity error. Leave that target out and pass only its `depthBuffer`.

## Touch and a mouse cursor in menus

If a menu clicks what is under a cursor object, a touch moves the cursor and presses in the same frame, so the click can land on the entry
under the old position. Press when the finger is lifted, a few frames after touch-down, and only if it was not dragged.

## Gamepads that reconnect

Unity keeps an empty name in `Input.GetJoystickNames()` for a disconnected pad, and the pad can come back in another slot. Do not read
slot 1 only.

## Checking a rebuilt shader

`tools/shaders` compiles a shader with the same Unity version and compares every variant with the compiled shader in a game file you own.
A difference in the compiled code shows an error that looks fine in the source.
