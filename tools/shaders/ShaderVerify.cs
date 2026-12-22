// SIGNALIS port - shader verification compiler (editor script for the throwaway verification project
// recovery/shaderproj, copied to Assets/Editor). Compiles requested variants of rebuilt shaders for D3D11 with the same
// Unity 2020.3.36 compiler the game was built with, so tools/scripts/shader-verify.py can diff their DXBC against the
// shipped bytecode.
// Request file (tab separated, one variant per line):
//   shader name \t subshader index \t pass index \t vs|ps|gs|hs|ds \t space separated keywords \t output path [\t Android compiler platform]
// Output: <output path>.bin (CompileVariant ShaderData) and <output path>.txt (success, messages, cbuffers, textures).
// Run: Unity -batchmode -quit -projectPath recovery/shaderproj -executeMethod ShaderVerify.Run -request <file>
using System;
using System.IO;
using System.Text;
using UnityEditor;
using UnityEditor.Rendering;
using UnityEngine;
using UnityEngine.Rendering;

public static class ShaderVerify
{
	public static void Run()
	{
		string[] args = Environment.GetCommandLineArgs();
		string request = null;
		for (int i = 0; i < args.Length - 1; i++)
		{
			if (args[i] == "-request")
			{
				request = args[i + 1];
			}
		}
		AssetDatabase.Refresh();
		foreach (string line in File.ReadAllLines(request))
		{
			if (line.Trim().Length == 0)
			{
				continue;
			}
			string[] f = line.Split('\t');
			string outPath = f[5];
			StringBuilder sb = new StringBuilder();
			try
			{
				Shader shader = Shader.Find(f[0]);
				if (shader == null)
				{
					throw new Exception("shader not found: " + f[0]);
				}
				// errors of the import itself (a broken surface shader otherwise just compares as its Fallback)
				foreach (ShaderMessage m in ShaderUtil.GetShaderMessages(shader))
				{
					if (m.severity == UnityEditor.Rendering.ShaderCompilerMessageSeverity.Error)
					{
						sb.AppendLine("message import Error " + m.message + " " + m.file + ":" + m.line);
					}
				}
				if (f[3] == "surface")
				{
					// internal ShaderUtil.OpenParsedSurfaceShader writes Temp/GeneratedFromSurface-<name>.shader
					typeof(ShaderUtil).GetMethod("OpenParsedSurfaceShader", System.Reflection.BindingFlags.Static |
						System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Public)
						.Invoke(null, new object[] { shader });
					string gen = "Temp/GeneratedFromSurface-" + shader.name.Replace('/', '-') + ".shader";
					File.Copy(gen, outPath + ".surface.shader", true);
					sb.AppendLine("generated " + gen);
					File.WriteAllText(outPath + ".txt", sb.ToString());
					continue;
				}
				ShaderData data = ShaderUtil.GetShaderData(shader);
				ShaderData.Pass pass = data.GetSubshader(int.Parse(f[1])).GetPass(int.Parse(f[2]));
				ShaderType type = f[3] == "vs" ? ShaderType.Vertex : f[3] == "ps" ? ShaderType.Fragment :
					f[3] == "gs" ? ShaderType.Geometry : f[3] == "hs" ? ShaderType.Hull : ShaderType.Domain;
				string[] keywords = f[4].Length == 0 ? new string[0] : f[4].Split(' ');
				// optional 7th field: another compiler platform (GLES3x, Vulkan), compiled for Android
				bool android = f.Length > 6 && f[6].Length > 0;
				ShaderCompilerPlatform platform = android ?
					(ShaderCompilerPlatform)Enum.Parse(typeof(ShaderCompilerPlatform), f[6]) : ShaderCompilerPlatform.D3D;
				ShaderData.VariantCompileInfo info = pass.CompileVariant(type, keywords, platform,
					android ? BuildTarget.Android : BuildTarget.StandaloneWindows64);
				sb.AppendLine("success " + info.Success);
				foreach (ShaderMessage m in info.Messages)
				{
					sb.AppendLine("message " + m.severity + " " + m.message + " " + m.file + ":" + m.line);
				}
				foreach (ShaderData.ConstantBufferInfo cb in info.ConstantBuffers)
				{
					sb.AppendLine("cbuffer " + cb.Name + " size " + cb.Size);
					foreach (ShaderData.ConstantInfo c in cb.Fields)
					{
						sb.AppendLine("  " + c.Name + " " + c.ConstantType + " " + c.DataType + " @" + c.Index + " " +
							c.Rows + "x" + c.Columns + " [" + c.ArraySize + "]");
					}
				}
				foreach (ShaderData.TextureBindingInfo t in info.TextureBindings)
				{
					sb.AppendLine("texture " + t.Name + " t" + t.Index + " s" + t.SamplerIndex + " " + t.Dim +
						(t.Multisampled ? " ms" : ""));
				}
				if (info.Success)
				{
					File.WriteAllBytes(outPath + ".bin", info.ShaderData);
				}
			}
			catch (Exception e)
			{
				sb.AppendLine("exception " + e);
			}
			File.WriteAllText(outPath + ".txt", sb.ToString());
		}
	}

	// Whole-shader check: builds every .shader in Assets/Test into an uncompressed asset bundle without type trees for
	// StandaloneWindows64 (D3D11 only), so tools/scripts/shader-verify.py --bundle can parse the serialized Shader object
	// with unity_shader_raw.py and compare it field by field with the game's.
	// Run: Unity -batchmode -quit -projectPath recovery/shaderproj -executeMethod ShaderVerify.Bundle -out <dir>
	public static void Bundle()
	{
		string[] args = Environment.GetCommandLineArgs();
		string outDir = null;
		for (int i = 0; i < args.Length - 1; i++)
		{
			if (args[i] == "-out")
			{
				outDir = args[i + 1];
			}
		}
		AssetDatabase.Refresh();
		PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.StandaloneWindows64, false);
		PlayerSettings.SetGraphicsAPIs(BuildTarget.StandaloneWindows64, new GraphicsDeviceType[] { GraphicsDeviceType.Direct3D11 });
		string[] guids = AssetDatabase.FindAssets("t:Shader", new string[] { "Assets/Test" });
		string[] paths = new string[guids.Length];
		for (int i = 0; i < guids.Length; i++)
		{
			paths[i] = AssetDatabase.GUIDToAssetPath(guids[i]);
		}
		// -variants <file>: "LIGHTMODE \t keywords" per game program; a ShaderVariantCollection of them goes into the bundle
		// so shader_feature variants the game shipped (kept there by its materials) are built too
		string variants = null;
		for (int i = 0; i < args.Length - 1; i++)
		{
			if (args[i] == "-variants")
			{
				variants = args[i + 1];
			}
		}
		if (variants != null && paths.Length > 0)
		{
			// a third column names the shader (shader-batch.py builds many at once); without it the first one is meant
			var byName = new System.Collections.Generic.Dictionary<string, Shader>();
			foreach (string sp in paths)
			{
				Shader s = AssetDatabase.LoadAssetAtPath<Shader>(sp);
				byName[s.name] = s;
			}
			ShaderVariantCollection svc = new ShaderVariantCollection();
			StringBuilder log = new StringBuilder();
			foreach (string line in File.ReadAllLines(variants))
			{
				if (line.Trim().Length == 0)
				{
					continue;
				}
				string[] f = line.Split('\t');
				Shader shader = f.Length > 2 ? byName[f[2]] : AssetDatabase.LoadAssetAtPath<Shader>(paths[0]);
				PassType pt = PassTypeOf(f[0]);
				string[] kw = f.Length < 2 || f[1].Length == 0 ? new string[0] : f[1].Split(' ');
				try
				{
					svc.Add(new ShaderVariantCollection.ShaderVariant(shader, pt, kw));
				}
				catch (Exception e)
				{
					log.AppendLine("variant not added: " + line + " (" + e.Message + ")");
				}
			}
			AssetDatabase.CreateAsset(svc, "Assets/Test/verify.shadervariants");
			File.WriteAllText(Path.Combine(outDir + "-svc.txt"), log.ToString());
			Array.Resize(ref paths, paths.Length + 1);
			paths[paths.Length - 1] = "Assets/Test/verify.shadervariants";
		}
		Directory.CreateDirectory(outDir);
		AssetBundleBuild b = new AssetBundleBuild { assetBundleName = "verify", assetNames = paths };
		BuildPipeline.BuildAssetBundles(outDir, new AssetBundleBuild[] { b },
			BuildAssetBundleOptions.UncompressedAssetBundle | BuildAssetBundleOptions.DisableWriteTypeTree |
			BuildAssetBundleOptions.ForceRebuildAssetBundle, BuildTarget.StandaloneWindows64);
	}

	static PassType PassTypeOf(string lightMode)
	{
		switch (lightMode.ToUpperInvariant())
		{
			case "VERTEX": return PassType.Vertex;
			case "VERTEXLM": return PassType.VertexLM;
			case "FORWARDBASE": return PassType.ForwardBase;
			case "FORWARDADD": return PassType.ForwardAdd;
			case "PREPASSBASE": return PassType.LightPrePassBase;
			case "PREPASSFINAL": return PassType.LightPrePassFinal;
			case "SHADOWCASTER": return PassType.ShadowCaster;
			case "DEFERRED": return PassType.Deferred;
			case "META": return PassType.Meta;
			case "MOTIONVECTORS": return PassType.MotionVectors;
			case "SCRIPTABLERENDERPIPELINE": return PassType.ScriptableRenderPipeline;
			case "SRPDEFAULTUNLIT": return PassType.ScriptableRenderPipelineDefaultUnlit;
			default: return PassType.Normal;
		}
	}
}
