// SIGNALIS Android port - headless build entry points.
// Usage:
//   Unity.exe -batchmode -quit -projectPath <proj> -buildTarget Android -executeMethod PortBuild.BuildDevApk
//             [-portStartScene Assets/Scenes/Levels/PEN_Wreck.unity] [-portOut C:\signalis\build\x.apk]
// Every device build is IL2CPP + ARM64 (decision D6 in PORTING_NOTES.md).
using System;
using System.IO;
using System.Linq;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEngine;
using UnityEngine.Rendering;

public static class PortBuild
{
    const string PackageId = "local.signalisport.dev";
    const int MinSdk = 29;
    const int TargetSdk = 30; // highest platform shipped with Unity 2020.3's SDK / AGP 4.0 (R5)
    static readonly string[] Defines = { "DISABLESTEAMWORKS", "PORT_ANDROID", "PORT_NO_STEAM_INPUT", "PORT_NO_ACHIEVEMENTS" };

    [MenuItem("Port/Apply Android Settings")]
    public static void ApplyAndroidSettings() { ApplyAndroidSettings(false); }

    static void ApplyAndroidSettings(bool release)
    {
        var g = BuildTargetGroup.Android;
        PlayerSettings.SetApplicationIdentifier(g, PackageId);
        PlayerSettings.productName = release ? "SIGNALIS" : "SIGNALIS (port dev)";
        PlayerSettings.bundleVersion = release ? "0.3.11" : "0.1.0-dev";
        PlayerSettings.Android.bundleVersionCode = 1; // Gradle rejects versionCode 0 (project default)
        // The PC build's default cursor texture is not CPU-readable/RGBA32, which logs a build error (StrictMode fail)
        // and a runtime warning. Touch devices have no cursor, so drop it.
        PlayerSettings.defaultCursor = null;
        // Unity Personal forces the "Made with Unity" splash (only Plus/Pro can disable it). The PC game had no
        // splash, but its settings still carry a white background image with a blurred warning. Use a plain
        // black splash with the light logo so the startup looks as close to the original as the licence allows.
        PlayerSettings.SplashScreen.background = null;
        PlayerSettings.SplashScreen.backgroundPortrait = null;
        PlayerSettings.SplashScreen.backgroundColor = Color.black;
        PlayerSettings.SplashScreen.unityLogoStyle = PlayerSettings.SplashScreen.UnityLogoStyle.LightOnDark;
        PlayerSettings.SplashScreen.animationMode = PlayerSettings.SplashScreen.AnimationMode.Static;
        PlayerSettings.SplashScreen.logos = new PlayerSettings.SplashScreenLogo[0];
        PlayerSettings.SplashScreen.overlayOpacity = 0f;
        PlayerSettings.SetScriptingBackend(g, ScriptingImplementation.IL2CPP);
        PlayerSettings.SetManagedStrippingLevel(g, ManagedStrippingLevel.Low);
        PlayerSettings.SetIl2CppCompilerConfiguration(g, release ? Il2CppCompilerConfiguration.Release : Il2CppCompilerConfiguration.Debug);
        PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
        PlayerSettings.Android.minSdkVersion = (AndroidSdkVersions)MinSdk;
        PlayerSettings.Android.targetSdkVersion = (AndroidSdkVersions)TargetSdk;
        PlayerSettings.Android.forceInternetPermission = false;
        PlayerSettings.Android.preferredInstallLocation = AndroidPreferredInstallLocation.Auto;
        PlayerSettings.Android.minifyRelease = false;
        PlayerSettings.Android.minifyDebug = false;
        PlayerSettings.Android.useAPKExpansionFiles = false; // sideload dev build: single APK
        PlayerSettings.defaultInterfaceOrientation = UIOrientation.AutoRotation;
        PlayerSettings.allowedAutorotateToLandscapeLeft = true;
        PlayerSettings.allowedAutorotateToLandscapeRight = true;
        PlayerSettings.allowedAutorotateToPortrait = false;
        PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;

        // Graphics: Vulkan primary, GLES3 fallback. No GLES2.
        PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.Android, false);
        PlayerSettings.SetGraphicsAPIs(BuildTarget.Android, new[] { GraphicsDeviceType.Vulkan, GraphicsDeviceType.OpenGLES3 });
        // The converted PC files keep normal maps as (255, y, y, x). Shaders must read them so, not as plain x, y, z.
        PlayerSettings.SetNormalMapEncoding(g, NormalMapEncoding.DXT5nm);
        // As in the PC game: drawing on its own thread, and memory cleaned up in small steps (its boot.config has no
        // gfx-disable-mt-rendering and has gc-max-time-slice=3). Without them one core did everything: 100% on the Pixel 9a.
        PlayerSettings.SetMobileMTRendering(g, true);
        PlayerSettings.gcIncremental = true;
        // Unity's Android defaults are simpler than the PC game's settings: low or medium Standard shader (675 materials use it),
        // no detail normals, no reflection blending, R11G11B10 instead of half-float HDR. Use the PC values here too.
        foreach (var tier in new[] { GraphicsTier.Tier1, GraphicsTier.Tier2, GraphicsTier.Tier3 })
        {
            var pc = UnityEditor.Rendering.EditorGraphicsSettings.GetTierSettings(BuildTargetGroup.Standalone, tier);
            UnityEditor.Rendering.EditorGraphicsSettings.SetTierSettings(g, tier, pc);
            var t = UnityEditor.Rendering.EditorGraphicsSettings.GetTierSettings(g, tier);
            Debug.Log($"[PortBuild] {tier}: same as PC={t.Equals(pc)} quality={t.standardShaderQuality} hdrMode={t.hdrMode} detail={t.detailNormalMap} cascades={t.cascadedShadowMaps}");
        }
        PlayerSettings.colorSpace = PlayerSettings.colorSpace; // keep the game's setting; logged below

        var existing = PlayerSettings.GetScriptingDefineSymbolsForGroup(g)
            .Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries);
        PlayerSettings.SetScriptingDefineSymbolsForGroup(g, string.Join(";", existing.Union(Defines).Distinct()));

        EditorUserBuildSettings.androidBuildSystem = AndroidBuildSystem.Gradle;
        // Dev builds compile with DEVELOPMENT_BUILD, so FMOD's C# wrapper loads the logging libs (libfmodL.so).
        // FMOD's build preprocessor picks which .so files to pack from this editor flag, not from BuildOptions,
        // so it must match or the APK ships libfmod.so and FMOD fails with "libfmodL.so not found".
        EditorUserBuildSettings.development = !release;
        EditorUserBuildSettings.buildAppBundle = false;
        EditorUserBuildSettings.exportAsGoogleAndroidProject = false;
        AssetDatabase.SaveAssets();

        Debug.Log($"[PortBuild] settings: id={PackageId} IL2CPP ARM64 minSdk={MinSdk} targetSdk={TargetSdk} " +
                  $"gfx=Vulkan,GLES3 colorSpace={PlayerSettings.colorSpace} defines={PlayerSettings.GetScriptingDefineSymbolsForGroup(g)}");
    }

    /// <summary>The build that goes into the launcher for players: no debugging, FMOD without its logging libraries.</summary>
    public static void BuildReleaseApk() { Build(true); }

    public static void BuildDevApk() { Build(false); }

    static void Build(bool release)
    {
        ApplyAndroidSettings(release);
        var startScene = Arg("-portStartScene");
        var outPath = Arg("-portOut") ?? (release ? @"C:\signalis\build\signalis-release-arm64.apk" : @"C:\signalis\build\signalis-dev-arm64.apk");
        Directory.CreateDirectory(Path.GetDirectoryName(outPath));

        var scenes = EditorBuildSettings.scenes.Where(s => s.enabled).Select(s => s.path).ToList();
        // -portOnlyScenes "Assets/Scenes/Pregame/MainMenu.unity;Assets/Scenes/Levels/PEN_Wreck.unity"
        // Quick test builds: pack only these scenes (much faster than all 30).
        var only = Arg("-portOnlyScenes");
        if (!string.IsNullOrEmpty(only))
        {
            scenes = only.Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries).Select(x => x.Trim()).ToList();
            foreach (var sc in scenes) if (!File.Exists(sc)) Fail($"scene not found: {sc}");
        }
        if (!string.IsNullOrEmpty(startScene))
        {
            if (!File.Exists(startScene)) Fail($"start scene not found: {startScene}");
            scenes.Remove(startScene);
            scenes.Insert(0, startScene);
        }
        Debug.Log($"[PortBuild] {scenes.Count} scenes, first = {scenes[0]}");

        var opts = new BuildPlayerOptions
        {
            scenes = scenes.ToArray(),
            locationPathName = outPath,
            target = BuildTarget.Android,
            targetGroup = BuildTargetGroup.Android,
            options = release ? BuildOptions.None : BuildOptions.Development  // no StrictMode: original [ExecuteInEditMode] scripts (postVHSPro.OnDestroy) log edit-only errors during scene processing
        };
        var report = BuildPipeline.BuildPlayer(opts);
        var s = report.summary;
        Debug.Log($"[PortBuild] result={s.result} size={s.totalSize / (1024 * 1024)} MB time={s.totalTime} errors={s.totalErrors} warnings={s.totalWarnings} out={outPath}");
        foreach (var step in report.steps)
            Debug.Log($"[PortBuild] step {step.name}: {step.duration}");
        if (s.result != BuildResult.Succeeded) Fail("build failed");
    }

    static string Arg(string name)
    {
        var a = Environment.GetCommandLineArgs();
        var i = Array.IndexOf(a, name);
        return i >= 0 && i + 1 < a.Length ? a[i + 1] : null;
    }

    static void Fail(string msg)
    {
        Debug.LogError("[PortBuild] " + msg);
        EditorApplication.Exit(1);
    }
}
