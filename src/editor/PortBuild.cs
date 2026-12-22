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
    public static void ApplyAndroidSettings()
    {
        var g = BuildTargetGroup.Android;
        PlayerSettings.SetApplicationIdentifier(g, PackageId);
        PlayerSettings.productName = "SIGNALIS (port dev)";
        PlayerSettings.bundleVersion = "0.1.0-dev";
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
        PlayerSettings.SetIl2CppCompilerConfiguration(g, Il2CppCompilerConfiguration.Debug);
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
        PlayerSettings.colorSpace = PlayerSettings.colorSpace; // keep the game's setting; logged below

        var existing = PlayerSettings.GetScriptingDefineSymbolsForGroup(g)
            .Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries);
        PlayerSettings.SetScriptingDefineSymbolsForGroup(g, string.Join(";", existing.Union(Defines).Distinct()));

        EditorUserBuildSettings.androidBuildSystem = AndroidBuildSystem.Gradle;
        // Dev builds compile with DEVELOPMENT_BUILD, so FMOD's C# wrapper loads the logging libs (libfmodL.so).
        // FMOD's build preprocessor picks which .so files to pack from this editor flag, not from BuildOptions,
        // so it must match or the APK ships libfmod.so and FMOD fails with "libfmodL.so not found".
        EditorUserBuildSettings.development = true;
        EditorUserBuildSettings.buildAppBundle = false;
        EditorUserBuildSettings.exportAsGoogleAndroidProject = false;
        AssetDatabase.SaveAssets();

        Debug.Log($"[PortBuild] settings: id={PackageId} IL2CPP ARM64 minSdk={MinSdk} targetSdk={TargetSdk} " +
                  $"gfx=Vulkan,GLES3 colorSpace={PlayerSettings.colorSpace} defines={PlayerSettings.GetScriptingDefineSymbolsForGroup(g)}");
    }

    public static void BuildDevApk()
    {
        ApplyAndroidSettings();
        var startScene = Arg("-portStartScene");
        var outPath = Arg("-portOut") ?? @"C:\signalis\build\signalis-dev-arm64.apk";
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
            options = BuildOptions.Development  // no StrictMode: original [ExecuteInEditMode] scripts (postVHSPro.OnDestroy) log edit-only errors during scene processing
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
