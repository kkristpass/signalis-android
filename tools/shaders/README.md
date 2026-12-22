# Shader comparison tools

For Unity 2020.3.36f1 games built for Direct3D 11. They read game files that you own. No game data is included.

1. `unityfs-extract.py` unpacks a `data.unity3d`.
2. `shader-dump.py` lists the shaders and their compiled variants.
3. `shader-verify.py` and `shader-batch.py` compile your shader in a separate Unity project (with `ShaderVerify.cs` in `Assets/Editor`) and
   show the differences. `shader-compare.py` compares whole shaders.

Needs Python with `lz4`, the Windows SDK (`fxc.exe`) and Unity 2020.3.36f1. Some paths at the top of the scripts must be changed to yours.
