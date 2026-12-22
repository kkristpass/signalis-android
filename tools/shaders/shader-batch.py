# shader-batch.py <candidate .shader>... [--asm | --asm-all] [--dumps <dir>]
# shader-verify.py for many shaders in one Unity run. Default: whole-shader compare (like --bundle), one summary line per
# shader plus the first differences. --asm: DXBC diff of the first variant per pass and stage; --asm-all: every variant.
# The game dumps are read from recovery/shader-dump/<name> (make them with SHADER_HEX=1 shader-dump.py ... --asm).
import contextlib, difflib, importlib.util, io, os, re, shutil, subprocess, sys, time
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))
os.environ["SHADER_HEX"] = "1"


def load(fn):
    spec = importlib.util.spec_from_file_location(fn.replace("-", "_"), os.path.join(HERE, fn + ".py"))
    m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m


V = load("shader-verify"); C = load("shader-compare")
RAW = os.path.join(V.ROOT, "recovery", "raw-serialized")


def unity(method, log, *args):
    subprocess.run([V.UNITY, "-batchmode", "-quit", "-projectPath", V.PROJ, "-executeMethod", "ShaderVerify." + method,
                    *args, "-logFile", log], capture_output=True)
    seen = []
    for ln in open(log, encoding="utf-8", errors="replace"):
        if re.search(r"Shader error in|error CS", ln) and ln not in seen:
            seen.append(ln); print("  " + ln.strip()[:240])


def main():
    argv = sys.argv[1:]; dumps = os.path.join(V.ROOT, "recovery", "shader-dump")
    if "--dumps" in argv:
        i = argv.index("--dumps"); dumps = argv[i + 1]; del argv[i:i + 2]
    files = [a for a in argv if not a.startswith("--")]
    names = {f: V.shader_name(f) for f in files}
    test = os.path.join(V.PROJ, "Assets", "Test"); ed = os.path.join(V.PROJ, "Assets", "Editor")
    os.makedirs(test, exist_ok=True); os.makedirs(ed, exist_ok=True)
    shutil.copy(os.path.join(HERE, "ShaderVerify.cs"), ed)
    for f in os.listdir(test):
        p = os.path.join(test, f); shutil.rmtree(p) if os.path.isdir(p) else os.remove(p)
    for f in files:
        shutil.copy(f, test); d = os.path.dirname(os.path.abspath(f))
        for x in os.listdir(d):
            if x.endswith(".cginc"): shutil.copy(os.path.join(d, x), test)
    work = os.path.join(V.PROJ, "verify-out", time.strftime("%Y%m%d-%H%M%S") + "-%d" % os.getpid()); os.makedirs(work)
    log = os.path.join(work, "unity.log")
    if "--asm" in argv or "--asm-all" in argv:
        jobs = []
        for k, (f, n) in enumerate(names.items()):
            d = os.path.join(dumps, n.replace("/", "_")); seen = set()
            for ln in open(os.path.join(d, "variants.tsv"), encoding="utf-8"):
                r = ln.rstrip("\n").split("\t")
                if len(r) < 4: continue
                if "--asm-all" not in argv and tuple(r[1:4]) in seen: continue
                seen.add(tuple(r[1:4])); jobs.append((n, d, r, os.path.join(work, "%02d-%05d" % (k, int(r[0])))))
        req = os.path.join(work, "request.tsv")
        with open(req, "w", encoding="utf-8") as o:
            for n, d, r, b in jobs: o.write("%s\t%s\t%s\t%s\t%s\t%s\n" % (n, r[1], r[2], r[3], r[4] if len(r) > 4 else "", b))
        unity("Run", log, "-request", req)

        def one(j):
            n, d, r, b = j
            if not os.path.exists(b + ".bin"):
                return n, r, None, open(b + ".txt", encoding="utf-8").read() if os.path.exists(b + ".txt") else "no output, see " + log
            V.disasm_bin(b + ".bin", b + ".asm")
            g = V.asm_lines(os.path.join(d, "%05d.asm" % int(r[0]))); c = V.asm_lines(b + ".asm")
            return n, r, g == c, "" if g == c else "\n".join(list(difflib.unified_diff(g, c, "game", "candidate", n=1, lineterm=""))[:int(os.environ.get("DIFFLINES", 70))])
        ok = {}
        with ThreadPoolExecutor(4) as ex:
            for n, r, m, t in ex.map(one, jobs):
                a = ok.setdefault(n, [0, 0]); a[1] += 1; a[0] += bool(m)
                if not m and a[1] - a[0] <= int(os.environ.get("MAXDIFF", 4)): print("%s %s blob %s\n%s" % ("FAIL" if m is None else "DIFF", n, "/".join(r), t))
        for n, a in ok.items(): print("%d / %d  %s" % (a[0], a[1], n))
        return
    vf = os.path.join(work, "variants.tsv")
    with open(vf, "w", encoding="utf-8") as o:
        for n in names.values():
            seen = set()
            for ss in C.load_game(RAW, n)["subshaders"]:
                for p in ss["passes"]:
                    inv = {i: x for x, i in p["nameIndices"].items()}; lm = dict(p["state"]["m_Tags"]).get("LIGHTMODE", "")
                    for st in C.STAGES:
                        for sub in p[st]["subs"]:
                            kw = " ".join(sorted(inv[k] for k in sub["gkw"] + sub["lkw"]))
                            if (lm, kw) not in seen: seen.add((lm, kw)); o.write("%s\t%s\t%s\n" % (lm, kw, n))
    unity("Bundle", log, "-out", os.path.join(work, "bundle"), "-variants", vf)
    b = os.path.join(work, "bundle", "verify")
    if not os.path.exists(b): print("bundle build failed, see", log); return
    for n in names.values():
        r = subprocess.run([sys.executable, os.path.join(HERE, "shader-compare.py"), RAW, b, n], capture_output=True, text=True)
        ls = (r.stdout + r.stderr).strip().split("\n")
        print("== %s: %s" % (n, "IDENTICAL" if any("IDENTICAL" in x for x in ls) else "%d lines" % len(ls)))
        if not any("IDENTICAL" in x for x in ls): print("\n".join("   " + x[:260] for x in ls[:9]))


if __name__ == "__main__":
    main()
