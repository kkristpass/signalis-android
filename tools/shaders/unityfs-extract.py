# unityfs-extract.py <bundle> <outdir> [name-substring]
# Minimal UnityFS (format 7/8, 2020.3) reader: decompresses the LZ4 blocks of a bundle and writes its directory
# entries (serialized files / resS) to <outdir>. Used to read raw Shader records that AssetRipper's model drops.
import os, struct, sys
import lz4.block

def rd_cstr(b, i):
    j = b.index(b"\0", i); return b[i:j].decode(), j + 1

def main(path, outdir, want=None):
    f = open(path, "rb"); h = f.read(200)
    sig, i = rd_cstr(h, 0); ver = struct.unpack_from(">I", h, i)[0]; i += 4
    _, i = rd_cstr(h, i); _, i = rd_cstr(h, i)
    size, csize, usize, flags = struct.unpack_from(">QIII", h, i); i += 20
    if ver >= 7: i = (i + 15) & ~15
    f.seek(i if not flags & 0x80 else size - csize)
    info = f.read(csize)
    if flags & 0x3f == 2 or flags & 0x3f == 3: info = lz4.block.decompress(info, uncompressed_size=usize)
    data_start = i + csize if not flags & 0x80 else i
    if flags & 0x200: data_start = (data_start + 15) & ~15
    p = 16; nb = struct.unpack_from(">I", info, p)[0]; p += 4
    blocks = []
    for _ in range(nb):
        u, c, fl = struct.unpack_from(">IIH", info, p); p += 10; blocks.append((u, c, fl))
    nn = struct.unpack_from(">I", info, p)[0]; p += 4
    nodes = []
    for _ in range(nn):
        off, sz, fl = struct.unpack_from(">QQI", info, p); p += 20
        name, p = rd_cstr(info, p); nodes.append((off, sz, name))
    for off, sz, name in nodes: print(off, sz, name)
    if want is None: return
    # want: substring, or "@serialized" for every entry that is not a .resS / .resource stream
    if want == "@serialized":
        targets = [n for n in nodes if not n[2].endswith((".resS", ".resource"))]
    else:
        targets = [n for n in nodes if want in n[2]]
    os.makedirs(outdir, exist_ok=True)
    outs = {name: open(os.path.join(outdir, name.replace("/", "_")), "wb") for _, _, name in targets}
    need_end = max(o + s for o, s, _ in targets)
    f.seek(data_start); upos = 0
    for u, c, fl in blocks:
        if upos >= need_end: break
        raw = f.read(c); t = fl & 0x3f
        chunk = raw if t == 0 else lz4.block.decompress(raw, uncompressed_size=u)
        for off, sz, name in targets:
            a, b = max(off, upos), min(off + sz, upos + u)
            if a < b: outs[name].write(chunk[a - upos:b - upos])
        upos += u
    for o in outs.values(): o.close()
    print("wrote", len(targets), "entries")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
