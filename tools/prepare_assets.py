#!/usr/bin/env python3
"""Siapkan aset asli Storm Passage v2 dari folder unduhan sumber resmi.

Sumber mentah (CC0/CC-BY, lihat ATTRIBUTION.md) diunduh oleh
tools/download_assets.py ke $SP_ASSETS_SRC (default ~/workspace/storm-passage-v2-assets).
Skrip ini memilih subset yang benar-benar dipakai game, menurunkan resolusi
tekstur (kapal/terrain 2K, props 1K, HDRI 2K/1K) dan menulis ke assets/.
Tidak ada aset buatan kode/AI: semua model/tekstur/audio berasal dari sumber itu.
"""
import os, shutil, subprocess, sys, zipfile
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SRC = Path(os.environ.get("SP_ASSETS_SRC", Path.home() / "workspace/storm-passage-v2-assets"))
DST = ROOT / "assets"

def log(*a): print("[prepare]", *a, flush=True)

def extract_glbs(zip_path, out_dir, names=None):
    out_dir.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(zip_path) as z:
        for n in z.namelist():
            base = Path(n).name
            if not base.lower().endswith(".glb"):
                continue
            if names and base not in names:
                continue
            (out_dir / base).write_bytes(z.read(n))
    log(out_dir.relative_to(ROOT), len(list(out_dir.glob('*.glb'))), "glb")

def downscale_img(src: Path, dst: Path, max_size: int, quality=88):
    dst.parent.mkdir(parents=True, exist_ok=True)
    with Image.open(src) as im:
        im = im.convert("RGB")
        if max(im.size) > max_size:
            im.thumbnail((max_size, max_size), Image.LANCZOS)
        im.save(dst, "JPEG", quality=quality)

def copy_polyhaven_model(src_dir: Path, out_name: str, tex_size=1024):
    """Salin folder glTF Poly Haven utuh, tekstur diturunkan resolusinya."""
    out = DST / "props" / out_name
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)
    for f in src_dir.iterdir():
        if f.is_file():
            shutil.copy2(f, out / f.name)
    tex = src_dir / "textures"
    if tex.is_dir():
        for f in tex.iterdir():
            if f.suffix.lower() in (".jpg", ".jpeg"):
                downscale_img(f, out / "textures" / f.name, tex_size)
            elif f.is_file():
                (out / "textures").mkdir(exist_ok=True)
                shutil.copy2(f, out / "textures" / f.name)
    log("prop", out_name)

def main():
    if not SRC.is_dir():
        sys.exit(f"Sumber aset tidak ada: {SRC} — jalankan tools/download_assets.py dulu")
    if DST.exists():
        shutil.rmtree(DST)
    DST.mkdir(parents=True)

    # --- Kapal & karakter (GLB Kenney CC0) ---
    extract_glbs(SRC / "ships/kenney-watercraft-kit.zip", DST / "ships")
    extract_glbs(SRC / "ships/kenney-pirate-kit.zip", DST / "pirate")
    extract_glbs(SRC / "characters/kenney-mini-characters.zip", DST / "characters",
                 {f"character-{s}.glb" for s in
                  ["male-a","male-b","male-c","male-d","male-e","male-f","male-g",
                   "female-a","female-b","female-c","female-d","female-e","female-f",
                   "worker","soldier"]} | {"item-luggage.glb", "item-luggage-upright.glb"})
    # --- Kota/pelabuhan/alam/kendaraan/furnitur ---
    extract_glbs(SRC / "props/kenney-city-kit-industrial.zip", DST / "city")
    # city-kit-roads hanya FBX (Godot 4.5 mengimpor FBX via ufbx)
    roads = DST / "roads"; roads.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(SRC / "props/kenney-city-kit-roads.zip") as z:
        for n in z.namelist():
            if n.lower().endswith(".fbx"):
                (roads / Path(n).name).write_bytes(z.read(n))
    log("roads fbx", len(list(roads.glob('*.fbx'))))
    extract_glbs(SRC / "props/kenney-car-kit.zip", DST / "cars",
                 {"sedan.glb","suv-luxury.glb","taxi.glb","van.glb","truck.glb",
                  "truck-flat.glb","delivery.glb","police.glb","ambulance.glb",
                  "firetruck.glb","tractor.glb","hatchback-sports.glb"})
    extract_glbs(SRC / "props/kenney-nature-kit.zip", DST / "nature")
    extract_glbs(SRC / "props/kenney-furniture-kit.zip", DST / "furniture")

    # --- Props fotorealistik Poly Haven (tekstur 1K; kapal museum 2K) ---
    for d in sorted((SRC / "props").glob("polyhaven-*-2k")):
        if any(k in d.name for k in ("island_tree", "coast_rocks")):
            continue  # bin 40-60MB/model: terlalu berat untuk mobile, diganti nature-kit
        copy_polyhaven_model(d, d.name.replace("polyhaven-", "").replace("-2k", ""), 1280)
    for d in sorted((SRC / "props/bridge").glob("polyhaven-*-2k")):
        copy_polyhaven_model(d, "bridge_" + d.name.replace("polyhaven-", "").replace("-2k", ""), 1024)
    copy_polyhaven_model(SRC / "ships/polyhaven-ship_pinnace-2k", "ship_pinnace", 2048)
    copy_polyhaven_model(SRC / "ships/polyhaven-dutch_ship_medium-2k", "dutch_ship_medium", 2048)

    # --- Tekstur PBR Poly Haven 4K -> 2K (diffuse+normal+arm saja) ---
    for d in sorted((SRC / "textures").glob("polyhaven-*-4k")):
        name = d.name.replace("polyhaven-", "").replace("-4k", "")
        for f in d.iterdir():
            if any(k in f.name for k in ("_diff_", "_nor_gl_", "_arm_")):
                kind = "diff" if "_diff_" in f.name else ("nor" if "_nor_gl_" in f.name else "arm")
                downscale_img(f, DST / "textures" / f"{name}_{kind}.jpg", 2048)
        log("texture", name)
    # --- Tekstur ambientCG ---
    for zp in sorted((SRC / "textures").glob("*.zip")):
        name = zp.name.split("_")[0].lower()
        with zipfile.ZipFile(zp) as z:
            for n in z.namelist():
                for key, kind in (("_Color", "diff"), ("_NormalGL", "nor"), ("_Roughness", "rough")):
                    if key in n and n.endswith(".jpg"):
                        tmp = DST / "textures" / f"{name}_{kind}.jpg"
                        tmp.parent.mkdir(parents=True, exist_ok=True)
                        tmp.write_bytes(z.read(n))
                        downscale_img(tmp, tmp, 2048)
        log("texture ambientcg", name)

    # --- HDRI langit (siang/senja/malam/mendung) 4K -> 2K/1K ---
    hdri_plan = {"simons_town_harbour_4k.hdr": 2048, "small_harbour_sunset_4k.hdr": 2048,
                 "qwantani_night_puresky_4k.hdr": 2048, "kloofendal_overcast_puresky_4k.hdr": 2048,
                 "kloofendal_48d_partly_cloudy_puresky_4k.hdr": 2048, "venice_sunset_4k.hdr": 2048}
    (DST / "hdri").mkdir(exist_ok=True)
    for fn, size in hdri_plan.items():
        src = SRC / "hdri" / fn
        if not src.exists():
            continue
        out = DST / "hdri" / fn.replace("_4k", f"_{size//1024}k")
        subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(src),
                        "-vf", f"scale={size}:{size//2}", str(out)], check=True)
        log("hdri", out.name, out.stat().st_size // 1024, "KB")

    # --- Audio asli -> OGG loop/trim ---
    audio = DST / "audio"; audio.mkdir(exist_ok=True)
    def conv(src, name, seconds=None, q=5):
        if not Path(src).exists():
            log("audio MISSING", src); return
        cmd = ["ffmpeg", "-y", "-v", "error", "-i", str(src)]
        if seconds: cmd += ["-t", str(seconds)]
        cmd += ["-c:a", "libvorbis", "-q:a", str(q), str(audio / name)]
        subprocess.run(cmd, check=True); log("audio", name)
    conv(SRC/"audio/oga-sea-and-river-wave-sounds/VistulaShort_0.mp3", "sea_loop.ogg", 300)
    conv(SRC/"audio/oga-beach-ocean-waves/wave_01_cc0-18363__jasinski__alkaibeach.flac", "waves_beach.ogg", 240)
    conv(SRC/"audio/oga-water-waves/wave_02_cc0-11505__transitking__wavesound.flac", "waves_harbour.ogg", 240)
    conv(SRC/"audio/wikimedia/WWS_IcebreakerKunashipsengine.ogg", "engine_big.ogg", 60)      # CC-BY
    conv(SRC/"audio/wikimedia/WWS_CombustionengineAndoriaS301D.ogg", "engine_small.ogg", 60)  # CC-BY
    conv(SRC/"audio/wikimedia/WWS_IcebreakerKunashipssiren.ogg", "siren.ogg", 20)             # CC-BY
    conv(SRC/"audio/wikimedia/Blümlisalp_Horn.ogg", "horn_ship.ogg", 15)
    conv(SRC/"audio/wikimedia/Cruise_ship_Albatros_ship_horn.ogg", "horn_cruise.ogg", 15)
    conv(SRC/"audio/wikimedia/Fog_signal_Bremerhaven.ogg", "foghorn.ogg", 20)
    conv(SRC/"audio/wikimedia/Gulls_above_the_street_at_dawn.ogg", "gulls.ogg", 180)
    conv(SRC/"audio/wikimedia/Western_Gull_Golden_Gate_National_Recreation_Area.ogg", "gull_single.ogg", 30)
    conv(SRC/"audio/wikimedia/Rain_and_thunder_(1).ogg", "rain_thunder.ogg", 240)
    conv(SRC/"audio/oga-ambient-bird-sounds/birds-isaiah658_0.ogg", "birds.ogg", 180)
    # hujan loopable dari zip OGA
    rain_zip = SRC/"audio/oga-rain-loopable/Rain OGG.zip"
    if rain_zip.exists():
        with zipfile.ZipFile(rain_zip) as z:
            oggs = [n for n in z.namelist() if n.lower().endswith(".ogg")]
            if oggs:
                tmp = audio/"_rain_src.ogg"; tmp.write_bytes(z.read(oggs[0]))
                conv(tmp, "rain_loop.ogg", 60); tmp.unlink()
    # jingle menu + UI Kenney
    for zp, picks in [("kenney-music-jingles.zip", ["jingles_STEEL00", "jingles_STEEL01", "jingles_HIT00"]),
                      ("kenney-interface-sounds.zip", ["click_001", "confirmation_001", "back_001", "bong_001"]),
                      ("kenney-impact-sounds.zip", ["impactMetal_medium_000", "impactWood_medium_000"]),
                      ("kenney-rpg-audio.zip", ["doorOpen_1", "creak1"])]:
        p = SRC/"audio"/zp
        if not p.exists(): continue
        with zipfile.ZipFile(p) as z:
            for n in z.namelist():
                if any(Path(n).stem == pick for pick in picks):
                    (audio / Path(n).name).write_bytes(z.read(n)); log("audio", Path(n).name)

    # Render carousel/kartu misi (hasil render engine, di-commit di renders/)
    renders_src = ROOT / "renders"
    if renders_src.is_dir():
        (DST / "renders").mkdir(exist_ok=True)
        for f in renders_src.glob("*.png"):
            shutil.copy2(f, DST / "renders" / f.name)
    total = sum(f.stat().st_size for f in DST.rglob("*") if f.is_file())
    count = sum(1 for f in DST.rglob("*") if f.is_file())
    log(f"TOTAL {count} file, {total/1e6:.0f} MB di assets/")

if __name__ == "__main__":
    main()
