# shader-compare.py <game raw serialized dir> <candidate bundle> [shader name]
# Whole-shader comparison of a rebuilt shader against the game's: the candidate bundle comes from
# ShaderVerify.Bundle (shader-verify.py --bundle). Both Shader objects are read with unity_shader_raw.py and compared
# field by field after resolving name indices to names (so index numbering may differ): properties, subshader tags and
# LOD, fallback, every pass's render state, tags, names, keyword masks, program masks, common cbuffer layouts, and every
# subprogram (keyed by stage + keywords + tier): channels, requirements, and its blob entry (stats, param groups,
# bindings, Unity header, DXBC bytes). Prints every difference; "IDENTICAL" when there is none.
import os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import unity_shader_raw as U

STAGES = ("vertex", "fragment", "geometry", "hull", "domain", "raytracing")


def load_game(rawdir, name):
    for fn in sorted(os.listdir(rawdir)):
        d = open(os.path.join(rawdir, fn), "rb").read()
        try:
            objs = [o for o in U.objects(d) if o[1] == 48]
        except ValueError:
            continue
        for pid, _, off, size in objs:
            sh = U.shader(d, off)
            if sh["name"] == name:
                return sh
    raise SystemExit("game shader not found: " + name)


def load_bundle(path, name):
    import importlib.util
    spec = importlib.util.spec_from_file_location("ufs", os.path.join(os.path.dirname(os.path.abspath(__file__)), "unityfs-extract.py"))
    ufs = importlib.util.module_from_spec(spec); spec.loader.exec_module(ufs)
    out = path + ".x"
    import contextlib, io
    with contextlib.redirect_stdout(io.StringIO()):
        ufs.main(path, out, "@serialized")
    found = []
    for fn in os.listdir(out):
        d = open(os.path.join(out, fn), "rb").read()
        for pid, _, off, size in [o for o in U.objects(d) if o[1] == 48]:
            sh = U.shader(d, off)
            if sh["end"] - off != size:
                raise SystemExit("candidate parse size mismatch")
            found.append(sh)
    for sh in found:
        if name is None or sh["name"] == name:
            return sh
    raise SystemExit("candidate shader not found in bundle: %s (have %s)" % (name, [s["name"] for s in found]))


def norm_params(p, nm):
    def v(x):
        x = dict(x); x["name"] = nm(x["name"]); return x
    out = {}
    for k, lst in p.items():
        if k == "cbuffers":
            out[k] = sorted(({"name": nm(c["name"]), "size": c["size"], "partial": c["partial"],
                              "vectors": sorted((v(x) for x in c["vectors"]), key=lambda x: x["index"]),
                              "matrices": sorted((v(x) for x in c["matrices"]), key=lambda x: x["index"]),
                              "structs": [dict(v(s), vectors=[v(x) for x in s["vectors"]], matrices=[v(x) for x in s["matrices"]]) for s in c["structs"]]}
                             for c in lst), key=lambda c: c["name"])
        elif k == "samplers":
            out[k] = sorted((s["sampler"], s["bind"]) for s in lst)
        else:
            out[k] = sorted((v(x) for x in lst), key=lambda x: (x["name"], x.get("index", 0)))
    return out


def effective(com, e):
    """The layout a variant runs with: the program's common params (shared by every variant, so where Unity puts a
    param depends on the whole variant set) merged with the variant's own blob groups and bindings."""
    cbs = {}
    for c in com["cbuffers"]:
        m = cbs.setdefault(c["name"], {"size": c["size"], "members": set()})
        for v in c["vectors"]:
            m["members"].add((v["name"], v["index"], v["array"], v["type"], v.get("dim"), 1, 0))
        for v in c["matrices"]:
            m["members"].add((v["name"], v["index"], v["array"], v["type"], v.get("rows"), 4, 1))
        for st in c["structs"]:
            m["members"].add(("struct " + st["name"], st["index"], st["array"], st["size"], len(st["vectors"]) + len(st["matrices"]), 0, 0))
    for g in e["groups"]:
        m = cbs.setdefault(g["name"], {"size": g["size"], "members": set()})
        if m["size"] != g["size"]:
            m["size"] = (m["size"], g["size"])
        for v in g["params"]:
            if v["matrix"]:
                m["members"].add((v["name"], v["index"], v["array"], v["type"], v["rows"], 4, 1))
            else:
                m["members"].add((v["name"], v["index"], v["array"], v["type"], v["cols"], 1, 0))
        for st in g["structs"]:
            m["members"].add(("struct " + st["name"], st["index"], st["array"], st["size"], len(st["members"]), 0, 0))
    binds = set()
    for b in com["cbbindings"]:
        binds.add(("cb", b["name"], b["index"]))
    for t in com["textures"]:
        binds.add(("tex", t["name"], t["index"], t["sampler"], t["dim"], t["ms"]))
    for b in com["buffers"]:
        binds.add(("buf", b["name"], b["index"]))
    for b in e["binds"]:
        if b["kind"] == 1:
            binds.add(("cb", b["name"], b["reg"]))
        elif b["kind"] == 0:
            binds.add(("tex", b["name"], b["reg"], b["extra"], b["dim"], b["ms"]))
        else:
            binds.add(("kind%d" % b["kind"], b["name"], b["reg"], b["extra"]))
    return {"cbuffers": {k: {"size": v["size"], "members": sorted(v["members"])} for k, v in cbs.items()},
            "binds": sorted(binds), "samplers": com["samplers"], "uavs": com["uavs"]}


def norm_pass(p, ents):
    inv = {i: n for n, i in p["nameIndices"].items()}
    nm = lambda i: inv.get(i, "#%d" % i)
    r = {"type": p["type"], "state": p["state"], "programMask": p["programMask"], "instancing": p["instancing"],
         "proceduralInstancing": p["proceduralInstancing"], "useName": p["useName"], "name": p["name"],
         "textureName": p["textureName"], "tags": sorted(p["tags"]), "platforms": p["platforms"],
         "globalMask": set(nm(k) for k in p["globalMask"]), "localMask": set(nm(k) for k in p["localMask"])}
    # the name table (and the keyword masks) follow from the variant set, which the game build stripped; the names
    # themselves are checked through every variant's keywords and layout
    r["state"] = dict(p["state"]); r["state"]["m_Tags"] = sorted(p["state"]["m_Tags"])
    # gpuProgramID is a build-wide running number, not part of the shader
    del r["state"]["gpuProgramID"]
    for st in STAGES:
        prog = p[st]
        com = norm_params(prog["common"], nm)
        subs = {}
        for s in prog["subs"]:
            key = (tuple(sorted(nm(k) for k in s["gkw"])), tuple(sorted(nm(k) for k in s["lkw"])), s["tier"], s["type"])
            e = U.blob_entry(ents[s["blob"]])
            subs[key] = {"channels": s["channels"], "sourceMap": s["sourceMap"], "req": s["req"],
                         "params": norm_params(s["params"], nm), "stats": e["stats"], "gkw": e["gkw"], "lkw": e["lkw"],
                         "layout": effective(com, e), "unityHeader": e["unityHeader"].hex(), "dxbc": e["dxbc"]}
        r[st] = {"subs": subs}
    return r


def diff(a, b, path, out, extra=None):
    if isinstance(a, dict) and isinstance(b, dict):
        for k in sorted(set(a) | set(b), key=str):
            if k not in a:
                # the verification project keeps every fog / lightmap / instancing variant; the game's build stripped by
                # usage, so a variant only the candidate has is listed apart, not a difference
                if path.endswith(".subs") and extra is not None:
                    extra.append("%s.%s" % (path, k))
                else:
                    out.append("%s.%s: only in candidate" % (path, k))
            elif k not in b:
                out.append("%s.%s: only in game" % (path, k))
            else:
                diff(a[k], b[k], "%s.%s" % (path, k), out, extra)
    elif path.endswith(".passes") and isinstance(a, list) and isinstance(b, list) and len(a) != len(b):
        pk = lambda p: "%s/%s" % (p["state"]["m_Name"], dict(p["state"]["m_Tags"]).get("LIGHTMODE", ""))
        ka, kb = [pk(x) for x in a], [pk(x) for x in b]
        # player builds strip LightMode META passes; asset bundles (the candidate) keep them
        if [k for k in kb if not k.endswith("/META")] != ka:
            out.append("%s: game passes %s != candidate %s" % (path, ka, kb))
        elif extra is not None:
            extra.append("%s: candidate META pass(es), stripped from player builds" % path)
        # align by name / LightMode, in order, and compare the passes both have
        j = 0
        for i, x in enumerate(a):
            while j < len(b) and kb[j] != ka[i]:
                j += 1
            if j < len(b):
                diff(x, b[j], "%s[%s]" % (path, ka[i]), out, extra); j += 1
    elif isinstance(a, list) and isinstance(b, list) and len(a) == len(b):
        for i, (x, y) in enumerate(zip(a, b)):
            diff(x, y, "%s[%d]" % (path, i), out, extra)
    elif isinstance(a, set) and isinstance(b, set):
        if not a <= b:
            out.append("%s: game has %s that the candidate lacks" % (path, sorted(a - b)))
    elif a != b:
        if isinstance(a, bytes):
            out.append("%s: bytes differ (%d vs %d)" % (path, len(a), len(b)))
        else:
            out.append("%s: game %r != candidate %r" % (path, a, b))


def summary(sh):
    ents = U.d3d11_entries(sh)
    return {"name": sh["name"], "props": sh["props"], "fallback": sh["fallback"], "customEditor": sh["customEditor"],
            "deps": sh["deps"], "disableNoSubshadersMessage": sh["disableNoSubshadersMessage"],
            "subshaders": [{"tags": sorted(ss["tags"]), "lod": ss["lod"], "passes": [norm_pass(p, ents) for p in ss["passes"]]}
                           for ss in sh["subshaders"]]}


def main():
    rawdir, bundle = sys.argv[1], sys.argv[2]
    name = sys.argv[3] if len(sys.argv) > 3 else None
    cand = load_bundle(bundle, name)
    game = load_game(rawdir, cand["name"])
    out = []; extra = []
    diff(summary(game), summary(cand), "shader", out, extra)
    for line in out:
        print(line)
    if extra:
        print("(%d variants / META passes only in the candidate - stripped from the game build)" % len(extra))
    print("IDENTICAL" if not out else "%d differences" % len(out))


if __name__ == "__main__":
    main()
