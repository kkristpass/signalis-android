# shader-dump.py <raw serialized dir> <outdir> [--asm] [--list] [shader name ...]
# Dumps game shaders straight from the shipped serialized files (extract them with unityfs-extract.py ... @serialized).
# Per shader: <outdir>/<name with / -> _>/shader.txt (properties, subshaders, passes, render state, name table,
# per program the common cbuffer layout + every subprogram's keywords / channels / per-variant params / bindings) and,
# with --asm, <blob>.asm for every D3D11 subprogram (fxc /dumpbin of the DXBC). --list prints name, file, pathID.
# SHADER_HEX=1 in the environment prints literals as hex (exact constants); use it for dump and verify alike.
import os, struct, subprocess, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import unity_shader_raw as U

FXC = r"C:\Program Files (x86)\Windows Kits\10\bin\10.0.26100.0\x64\fxc.exe"
PROP_T = {0: "Color", 1: "Vector", 2: "Float", 3: "Range", 4: "Texture"}
TEXDIM = {1: "Any", 2: "2D", 3: "3D", 4: "Cube", 5: "2DArray", 6: "CubeArray"}
PTYPE = {15: "vs", 16: "vs", 17: "ps", 18: "ps", 19: "gs", 20: "gs", 21: "hs", 22: "ds"}  # DX11 VertexSM40/SM50, PixelSM40/SM50, GeometrySM40/SM50, HullSM50, DomainSM50
PARAMT = {0: "float", 1: "int", 2: "bool", 3: "half", 4: "short", 5: "uint"}
BLEND = ["Zero", "One", "DstColor", "SrcColor", "OneMinusDstColor", "SrcAlpha", "OneMinusSrcColor", "DstAlpha",
         "OneMinusDstAlpha", "SrcAlphaSaturate", "OneMinusSrcAlpha"]
CMP = ["Disabled", "Never", "Less", "Equal", "LEqual", "Greater", "NotEqual", "GEqual", "Always"]
CULL = ["Off", "Front", "Back"]
STOP = ["Keep", "Zero", "Replace", "IncrSat", "DecrSat", "Invert", "IncrWrap", "DecrWrap"]


def safe(n):
    return n.replace("/", "_").replace(":", "_").replace("?", "_").replace("*", "_").replace("\"", "_")


def fv(v, table=None):
    val, name = v
    if name != "<noninit>":
        return "[%s]" % name
    if table is not None and float(val).is_integer() and 0 <= int(val) < len(table):
        return table[int(val)]
    return ("%g" % val)


def state_lines(s):
    L = ["state name %r" % s["m_Name"]]
    for i, b in enumerate(s["rtBlend"]):
        if i > 0 and not s["rtSeparateBlend"]:
            break
        L.append("Blend%s %s %s, %s %s  BlendOp %s, %s  ColorMask %s" % (
            "" if not s["rtSeparateBlend"] else " " + str(i), fv(b["srcBlend"], BLEND), fv(b["destBlend"], BLEND),
            fv(b["srcBlendAlpha"], BLEND), fv(b["destBlendAlpha"], BLEND), fv(b["blendOp"]), fv(b["blendOpAlpha"]),
            fv(b["colMask"])))
    L.append("ZClip %s  ZTest %s  ZWrite %s  Cull %s  Conservative %s  Offset %s, %s  AlphaToMask %s" % (
        fv(s["zClip"]), fv(s["zTest"], CMP), fv(s["zWrite"]), fv(s["culling"], CULL), fv(s["conservative"]),
        fv(s["offsetFactor"]), fv(s["offsetUnits"]), fv(s["alphaToMask"])))
    for k in ("stencilOp", "stencilOpFront", "stencilOpBack"):
        o = s[k]
        L.append("%s pass %s fail %s zfail %s comp %s" % (k, fv(o["pass"], STOP), fv(o["fail"], STOP),
                                                         fv(o["zFail"], STOP), fv(o["comp"], CMP)))
    L.append("Stencil ReadMask %s WriteMask %s Ref %s" % (fv(s["stencilReadMask"]), fv(s["stencilWriteMask"]),
                                                          fv(s["stencilRef"])))
    L.append("fogMode %d fogStart %s fogEnd %s fogDensity %s fogColor (%s)" % (
        s["fogMode"], fv(s["fogStart"]), fv(s["fogEnd"]), fv(s["fogDensity"]),
        ", ".join(fv(c) for c in s["fogColor"][:4])))
    L.append("gpuProgramID %d  LOD %d  lighting %s  tags %s" % (s["gpuProgramID"], s["m_LOD"], s["lighting"], s["m_Tags"]))
    return L


def common_lines(c, nm):
    L = []
    def vn(v):
        return "%s %s%s @%d%s" % (nm(v["name"]), PARAMT.get(v["type"], v["type"]), v.get("dim", v.get("rows")), v["index"],
                                  "[%d]" % v["array"] if v["array"] else "")
    for cb in c["cbuffers"]:
        L.append("  cbuffer %s size %d%s" % (nm(cb["name"]), cb["size"], " (partial)" if cb["partial"] else ""))
        for v in sorted(cb["vectors"] + [dict(m, matrix=1) for m in cb["matrices"]], key=lambda x: x["index"]):
            L.append("    %s%s" % ("matrix " if v.get("matrix") else "", vn(v)))
        for st in cb["structs"]:
            L.append("    struct %s @%d[%d] size %d: %s" % (nm(st["name"]), st["index"], st["array"], st["size"],
                                                           [vn(v) for v in st["vectors"] + st["matrices"]]))
    for k in ("vectors", "matrices"):
        for v in c[k]:
            L.append("  global %s" % vn(v))
    for t in c["textures"]:
        L.append("  texture %s t%d s%d dim %s%s" % (nm(t["name"]), t["index"], t["sampler"], TEXDIM.get(t["dim"], t["dim"]),
                                                   " ms" if t["ms"] else ""))
    for b in c["buffers"]:
        L.append("  buffer %s %d [%d]" % (nm(b["name"]), b["index"], b["array"]))
    for b in c["cbbindings"]:
        L.append("  bind %s -> cb%d" % (nm(b["name"]), b["index"]))
    for u in c["uavs"]:
        L.append("  uav %s %d (orig %d)" % (nm(u["name"]), u["index"], u["orig"]))
    for s in c["samplers"]:
        L.append("  sampler 0x%x -> s%d" % (s["sampler"], s["bind"]))
    return L


def entry_lines(e):
    L = []
    for g in e["groups"]:
        if not g["params"] and not g["structs"] and not g["name"]:
            continue
        L.append("      group %s size %d" % (g["name"] or "<globals>", g["size"]))
        for p in g["params"]:
            L.append("        %s %s%dx%d%s @%d%s" % (p["name"], PARAMT.get(p["type"], p["type"]), p["rows"], p["cols"],
                                                     " matrix" if p["matrix"] else "", p["index"],
                                                     "[%d]" % p["array"] if p["array"] else ""))
        for st in g["structs"]:
            L.append("        struct %s @%d[%d] size %d" % (st["name"], st["index"], st["array"], st["size"]))
            for p in st["members"]:
                L.append("          %s %s%dx%d%s @%d" % (p["name"], PARAMT.get(p["type"], p["type"]), p["rows"], p["cols"],
                                                       " matrix" if p["matrix"] else "", p["index"]))
    for b in e["binds"]:
        if b["kind"] == 0:
            L.append("      tex %s t%d s%d %s%s" % (b["name"], b["reg"], b["extra"], TEXDIM.get(b["dim"], b["dim"]), " ms" if b["ms"] else ""))
        elif b["kind"] == 1:
            L.append("      cb %s cb%d" % (b["name"], b["reg"]))
        else:
            L.append("      bind kind %d %s %d %d" % (b["kind"], b["name"], b["reg"], b["extra"]))
    return L


def dump(sh, outdir, asm):
    os.makedirs(outdir, exist_ok=True)
    ents = U.d3d11_entries(sh) if 4 in sh["platforms"] else []
    L = ['Shader "%s"' % sh["name"], "Fallback %r  CustomEditor %r  deps %s" % (sh["fallback"], sh["customEditor"], sh["deps"]),
         "platforms %s  d3d11 entries %d" % (sh["platforms"], len(ents)), "", "Properties"]
    for p in sh["props"]:
        L.append("  %s%s (%r, %s) = %s%s  flags 0x%x" % (
            "".join("[%s]" % a for a in p["attrs"]), p["name"], p["desc"], PROP_T.get(p["type"], p["type"]),
            ["%g" % x for x in p["def"]], (" \"%s\" %s" % (p["defTex"], TEXDIM.get(p["texDim"], p["texDim"]))) if p["type"] == 4 else "",
            p["flags"]))
    V = []  # variants.tsv: blob, subshader, pass, stage, keywords (global + local) - input for shader-verify.py
    for si, ss in enumerate(sh["subshaders"]):
        L += ["", "SubShader %d  LOD %d  tags %s" % (si, ss["lod"], ss["tags"])]
        for pi, p in enumerate(ss["passes"]):
            inv = {v: k for k, v in p["nameIndices"].items()}
            nm = lambda i: inv.get(i, "#%d" % i)
            L += ["", "  Pass %d  type %d  name %r useName %r textureName %r  tags %s" % (pi, p["type"], p["name"], p["useName"], p["textureName"], p["tags"]),
                  "  programMask %d  instancing %s procedural %s" % (p["programMask"], p["instancing"], p["proceduralInstancing"]),
                  "  globalKeywordMask %s" % [nm(k) for k in p["globalMask"]],
                  "  localKeywordMask %s" % [nm(k) for k in p["localMask"]],
                  "  nameIndices %s" % sorted(p["nameIndices"].items(), key=lambda x: x[1])]
                  # nameIndices printed so keyword / param indices can be checked by hand
            L += ["    " + x for x in state_lines(p["state"])]
            for stage in ("vertex", "fragment", "geometry", "hull", "domain", "raytracing"):
                prog = p[stage]
                if not prog["subs"]:
                    continue
                L.append("    prog %s: %d subprograms" % (stage, len(prog["subs"])))
                L += ["    " + x for x in common_lines(prog["common"], nm)]
                for s in prog["subs"]:
                    e = U.blob_entry(ents[s["blob"]])
                    kw = [nm(k) for k in s["gkw"]] + ["L:" + nm(k) for k in s["lkw"]]
                    V.append("%d\t%d\t%d\t%s\t%s" % (s["blob"], si, pi, PTYPE.get(s["type"], s["type"]),
                                                     " ".join([nm(k) for k in s["gkw"]] + [nm(k) for k in s["lkw"]])))
                    L.append("    - blob %d %s tier %d kw %s req 0x%x stats %s ch %s%s" % (
                        s["blob"], PTYPE.get(s["type"], s["type"]), s["tier"], kw, s["req"], e["stats"],
                        s["channels"], "" if s["sourceMap"] in (0, 255) and not s["channels"] else " srcmap %d" % s["sourceMap"]))
                    if any(s["params"][k] for k in s["params"]):
                        L.append("      (subprogram params) %s" % s["params"])
                    if e["gkw"] != [nm(k) for k in s["gkw"]] and e["gkw"]:
                        L.append("      blob keywords %s" % e["gkw"])
                    L += entry_lines(e)
                    if asm:
                        fn = os.path.join(outdir, "%05d" % s["blob"])
                        if not os.path.exists(fn + ".asm"):
                            open(fn + ".dxbc", "wb").write(e["dxbc"])
                            subprocess.run([FXC, "/nologo"] + (["/Lx"] if os.environ.get("SHADER_HEX") else []) + ["/dumpbin", fn + ".dxbc", "/Fc", fn + ".asm"], capture_output=True)
                            os.remove(fn + ".dxbc")
    open(os.path.join(outdir, "shader.txt"), "w", encoding="utf-8").write("\n".join(L) + "\n")
    open(os.path.join(outdir, "variants.tsv"), "w", encoding="utf-8").write("\n".join(V) + "\n")


def main():
    rawdir, outdir = sys.argv[1], sys.argv[2]
    rest = sys.argv[3:]
    asm = "--asm" in rest; lst = "--list" in rest
    names = [a for a in rest if not a.startswith("--")]
    for fn in sorted(os.listdir(rawdir)):
        d = open(os.path.join(rawdir, fn), "rb").read()
        try:
            objs = [o for o in U.objects(d) if o[1] == 48]
        except ValueError:
            continue
        for pid, _, off, size in objs:
            sh = U.shader(d, off)
            if sh["end"] - off != size:
                raise ValueError("%s %s: parsed %d of %d bytes" % (fn, sh["name"], sh["end"] - off, size))
            if lst:
                print("%s\t%s\t%d" % (sh["name"], fn, pid))
            if names and sh["name"] not in names:
                continue
            if names or not lst:
                dump(sh, os.path.join(outdir, safe(sh["name"])), asm)
                print("dumped", sh["name"])


if __name__ == "__main__":
    main()
