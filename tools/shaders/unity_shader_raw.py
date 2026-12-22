# unity_shader_raw.py - reader for Shader (class 48) objects in a Unity 2020.3.36f1 serialized file (SerializedFile v22,
# no type trees), straight from the bytes. AssetRipper's model of this version drops SerializedProgram.m_CommonParameters
# (the per-program, name-index keyed cbuffer / texture layout), so its YAML cannot be used to rebuild shaders; this reads
# everything, including that block, and decodes the per-subprogram D3D11 blob entries (DXBC + per-variant params).
# Layout verified field-by-field against AssetRipper's YAML of the same assets (props, states, subprogram records).
import struct

import lz4.block


class R:
    def __init__(self, d, p=0):
        self.d, self.p = d, p

    def al(self):
        self.p = (self.p + 3) & ~3

    def i32(self):
        v = struct.unpack_from("<i", self.d, self.p)[0]; self.p += 4; return v

    def u32(self):
        v = struct.unpack_from("<I", self.d, self.p)[0]; self.p += 4; return v

    def i64(self):
        v = struct.unpack_from("<q", self.d, self.p)[0]; self.p += 8; return v

    def f32(self):
        v = struct.unpack_from("<f", self.d, self.p)[0]; self.p += 4; return v

    def u8(self):
        v = self.d[self.p]; self.p += 1; return v

    def s8(self):
        v = struct.unpack_from("<b", self.d, self.p)[0]; self.p += 1; return v

    def raw(self, n):
        b = self.d[self.p:self.p + n]; self.p += n; return b

    def boolal(self):
        v = self.u8() != 0; self.al(); return v

    def str(self):
        n = self.i32(); s = self.d[self.p:self.p + n].decode("utf-8", "replace"); self.p += n; self.al(); return s

    def bytes_al(self):
        n = self.i32(); b = self.d[self.p:self.p + n]; self.p += n; self.al(); return b

    def u16arr(self):
        n = self.i32(); v = list(struct.unpack_from("<%dH" % n, self.d, self.p)); self.p += 2 * n; self.al(); return v

    def u32arr(self):
        n = self.i32(); v = list(struct.unpack_from("<%dI" % n, self.d, self.p)); self.p += 4 * n; return v

    def arr(self, fn):
        return [fn() for _ in range(self.i32())]


# ---------------------------------------------------------------- serialized file
def objects(d):
    """Yields (pathID, classID, offset, size) for every object of a v22 SerializedFile."""
    ver = struct.unpack_from(">I", d, 8)[0]
    if ver < 22:
        raise ValueError("SerializedFile version %d not handled" % ver)
    meta_size, file_size, data_off = struct.unpack_from(">IQQ", d, 20)
    r = R(d, 48)
    while d[r.p] != 0:
        r.p += 1
    r.p += 1  # unity version
    r.p += 4  # target platform
    tt = r.u8() != 0
    if tt:
        raise ValueError("type trees present - not handled")
    classes = []
    for _ in range(r.i32()):
        cid = r.i32(); r.p += 1; r.p += 2  # stripped, script type index
        if cid == 114:
            r.p += 16
        r.p += 16
        classes.append(cid)
    for _ in range(r.i32()):
        r.al()
        pid = r.i64(); off = r.i64(); size = r.u32(); ti = r.i32()
        yield pid, classes[ti], data_off + off, size


# ---------------------------------------------------------------- SerializedShader (2020.3.36)
def fval(r):
    return (r.f32(), r.str())


def vval(r):
    return (fval(r), fval(r), fval(r), fval(r), r.str())


def tagmap(r):
    return r.arr(lambda: (r.str(), r.str()))


def state(r):
    s = {"m_Name": r.str()}
    s["rtBlend"] = [{k: fval(r) for k in ("srcBlend", "destBlend", "srcBlendAlpha", "destBlendAlpha", "blendOp",
                                         "blendOpAlpha", "colMask")} for _ in range(8)]
    s["rtSeparateBlend"] = r.boolal()
    for k in ("zClip", "zTest", "zWrite", "culling", "conservative", "offsetFactor", "offsetUnits", "alphaToMask"):
        s[k] = fval(r)
    for k in ("stencilOp", "stencilOpFront", "stencilOpBack"):
        s[k] = {kk: fval(r) for kk in ("pass", "fail", "zFail", "comp")}
    for k in ("stencilReadMask", "stencilWriteMask", "stencilRef", "fogStart", "fogEnd", "fogDensity"):
        s[k] = fval(r)
    s["fogColor"] = vval(r)
    s["fogMode"] = r.i32()
    s["gpuProgramID"] = r.i32()
    s["m_Tags"] = tagmap(r)
    s["m_LOD"] = r.i32()
    s["lighting"] = r.boolal()
    return s


def params(r):
    """SerializedProgramParameters (also the per-subprogram m_Parameters, empty in this build)."""
    def vec():
        v = (r.i32(), r.i32(), r.i32(), r.s8(), r.s8()); r.al(); return {"name": v[0], "index": v[1], "array": v[2], "type": v[3], "dim": v[4]}

    def mat():
        v = (r.i32(), r.i32(), r.i32(), r.s8(), r.s8()); r.al(); return {"name": v[0], "index": v[1], "array": v[2], "type": v[3], "rows": v[4]}

    def tex():
        v = (r.i32(), r.i32(), r.i32(), r.u8(), r.s8()); r.al(); return {"name": v[0], "index": v[1], "sampler": v[2], "ms": v[3], "dim": v[4]}

    def buf():
        return {"name": r.i32(), "index": r.i32(), "array": r.i32()}

    def struct_p():
        return {"name": r.i32(), "index": r.i32(), "array": r.i32(), "size": r.i32(),
                "vectors": r.arr(vec), "matrices": r.arr(mat)}

    def cb():
        c = {"name": r.i32(), "matrices": r.arr(mat), "vectors": r.arr(vec), "structs": r.arr(struct_p)}
        c["size"] = r.i32(); c["partial"] = r.boolal(); return c

    def uav():
        return {"name": r.i32(), "index": r.i32(), "orig": r.i32()}

    def smp():
        return {"sampler": r.u32(), "bind": r.i32()}

    return {"vectors": r.arr(vec), "matrices": r.arr(mat), "textures": r.arr(tex), "buffers": r.arr(buf),
            "cbuffers": r.arr(cb), "cbbindings": r.arr(buf), "uavs": r.arr(uav), "samplers": r.arr(smp)}


def subprogram(r):
    s = {"blob": r.u32()}
    n = r.i32(); s["channels"] = [(r.s8(), r.s8()) for _ in range(n)]; r.al()
    s["sourceMap"] = r.i32()
    s["gkw"] = r.u16arr(); s["lkw"] = r.u16arr()
    s["tier"] = r.s8(); s["type"] = r.s8(); r.al()
    s["params"] = params(r)
    s["req"] = r.i32()
    return s


def program(r):
    return {"subs": r.arr(lambda: subprogram(r)), "common": params(r)}


def sspass(r):
    p = {}
    p["editorHash"] = r.arr(lambda: r.raw(16).hex())
    p["platforms"] = list(r.bytes_al())
    p["localMask"] = r.u16arr(); p["globalMask"] = r.u16arr()
    p["nameIndices"] = dict(r.arr(lambda: (r.str(), r.i32())))
    p["type"] = r.i32()
    p["state"] = state(r)
    p["programMask"] = r.u32()
    for k in ("vertex", "fragment", "geometry", "hull", "domain", "raytracing"):
        p[k] = program(r)
    p["instancing"] = r.u8() != 0
    p["proceduralInstancing"] = r.u8() != 0
    r.al()
    p["useName"] = r.str(); p["name"] = r.str(); p["textureName"] = r.str()
    p["tags"] = tagmap(r)
    return p


def prop(r):
    return {"name": r.str(), "desc": r.str(), "attrs": r.arr(r.str), "type": r.i32(), "flags": r.u32(),
            "def": [r.f32() for _ in range(4)], "defTex": r.str(), "texDim": r.i32()}


def shader(d, off):
    r = R(d, off)
    sh = {"m_Name": r.str()}
    sh["props"] = r.arr(lambda: prop(r))
    sh["subshaders"] = r.arr(lambda: {"passes": r.arr(lambda: sspass(r)), "tags": tagmap(r), "lod": r.i32()})
    sh["name"] = r.str(); sh["customEditor"] = r.str(); sh["fallback"] = r.str()
    sh["deps"] = r.arr(lambda: (r.str(), r.str()))
    sh["disableNoSubshadersMessage"] = r.boolal()
    sh["platforms"] = r.u32arr()
    sh["offsets"] = r.arr(r.u32arr)
    sh["clen"] = r.arr(r.u32arr)
    sh["dlen"] = r.arr(r.u32arr)
    n = r.i32(); sh["blob"] = d[r.p:r.p + n]; r.p += n; r.al()
    sh["dependencies"] = r.arr(lambda: (r.i32(), r.i64()))
    sh["nonModifiableTextures"] = r.arr(lambda: (r.str(), r.i32(), r.i64()))
    sh["isBaked"] = r.boolal()
    sh["end"] = r.p
    return sh


# ---------------------------------------------------------------- D3D11 blob
def d3d11_entries(sh):
    """List of blob entries (bytes) of the D3D11 platform, indexed by m_BlobIndex."""
    # the platform blob is split in chunks (offsets/lengths are nested per platform); the entry table is at the start
    # of chunk 0 and every entry is (offset, length, chunk index)
    pi = sh["platforms"].index(4)
    chunks = []
    for o, c, u in zip(sh["offsets"][pi], sh["clen"][pi], sh["dlen"][pi]):
        chunks.append(lz4.block.decompress(sh["blob"][o:o + c], uncompressed_size=u))
    data = chunks[0]
    n = struct.unpack_from("<I", data, 0)[0]
    out = []
    for e in range(n):
        eo, ln, seg = struct.unpack_from("<III", data, 4 + 12 * e)
        out.append(chunks[seg][eo:eo + ln])
    return out


def blob_entry(b):
    """Decodes one 201806140 subprogram blob entry: header, DXBC, and the per-variant parameter groups."""
    r = R(b)
    e = {"version": r.i32(), "type": r.i32(), "stats": [r.i32() for _ in range(4)]}
    e["gkw"] = r.arr(r.str); e["lkw"] = r.arr(r.str)
    code = r.bytes_al()
    e["unityHeader"] = code[:38]
    e["dxbc"] = code[38:]
    e["sourceMap"] = r.i32()
    e["channels"] = [(r.i32(), r.i32()) for _ in range(r.i32())]
    def bparam():
        return {"name": r.str(), "type": r.i32(), "rows": r.i32(), "cols": r.i32(), "matrix": r.i32(),
                "array": r.i32(), "index": r.i32()}

    groups = []
    for g in range(r.i32()):
        name, size = (r.str(), r.i32())
        ps = r.arr(bparam)
        # struct params (instancing arrays): name, index, arraySize, structSize, members
        structs = r.arr(lambda: {"name": r.str(), "index": r.i32(), "array": r.i32(), "size": r.i32(),
                                 "members": r.arr(bparam)})
        groups.append({"name": name, "size": size, "params": ps, "structs": structs})
    e["groups"] = groups
    # resource bindings: name, kind, register, extra[, texture flags]
    #   kind 0 texture: t<register>, s<extra> (sampler slot), flags = dim << 1 | multisampled
    #   kind 1 cbuffer: cb<register>, extra = array size
    #   kind 2 buffer / 3 UAV: register, extra; kind 4 sampler: sampler state id, s<extra>
    binds = []
    for _ in range(r.i32()):
        bd = {"name": r.str(), "kind": r.i32(), "reg": r.i32(), "extra": r.i32()}
        if bd["kind"] == 0:
            f = r.u32(); bd["ms"] = f & 1; bd["dim"] = f >> 1
        binds.append(bd)
    e["binds"] = binds
    if r.p != len(b):
        raise ValueError("blob entry tail not fully consumed: %d of %d" % (r.p, len(b)))
    return e
