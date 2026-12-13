import os, re, json, subprocess, urllib.parse, zipfile, pathlib
ROOT=pathlib.Path(os.environ.get("SP_ASSETS_SRC", pathlib.Path.home()/"workspace/storm-passage-v2-assets"))
LOG=[]
def run(cmd): return subprocess.run(cmd,shell=True,text=True,capture_output=True)
def curl_text(u):
    return run(f'curl -sL -A "Mozilla/5.0 StormPassageAssetResearch/1.0" --max-time 60 "{u}"').stdout
def download(url,dest,meta):
    dest=pathlib.Path(dest); dest.parent.mkdir(parents=True,exist_ok=True)
    if dest.exists() and dest.stat().st_size>1000:
        print("SKIP",dest,flush=True)
    else:
        print("DL",url,flush=True)
        r=run(f'curl -fL --retry 2 --connect-timeout 20 --max-time 900 -A "Mozilla/5.0 StormPassageAssetResearch/1.0" -o "{dest}.part" "{url}"')
        if r.returncode!=0:
            print("FAIL",url,r.stderr[-300:],flush=True)
            LOG.append({**meta,"url":url,"path":str(dest.relative_to(ROOT)),"status":"FAILED"}); return False
        os.replace(str(dest)+".part",dest)
    size=dest.stat().st_size; ok="ok"
    if dest.suffix.lower()==".zip":
        try:
            z=zipfile.ZipFile(dest); ok=f"zip ok {len(z.namelist())} files" if not z.testzip() else "zip BAD"
        except Exception as e: ok=f"zip ERROR {e}"
    LOG.append({**meta,"url":url,"path":str(dest.relative_to(ROOT)),"size":size,"status":ok})
    print(" ->",size,ok,flush=True); return True
def kenney(slug,cat,use):
    page=f"https://kenney.nl/assets/{slug}"; html=curl_text(page)
    m=re.search(r"download-id='([^']+)'",html); lic="CC0 1.0" if "CC0" in html else "CEK MANUAL"
    if not m: LOG.append({"name":f"Kenney {slug}","source":page,"license":lic,"category":cat,"use":use,"status":"FAILED no download-id"}); return
    r=run(f'curl -s -A "Mozilla/5.0" -e "{page}" "https://kenney.nl/download-link/{m.group(1)}"')
    try: url=json.loads(r.stdout)["url"]
    except Exception: LOG.append({"name":f"Kenney {slug}","source":page,"license":lic,"category":cat,"use":use,"status":"FAILED download-link"}); return
    download(url,ROOT/cat/f"kenney-{slug}.zip",{"name":f"Kenney {slug}","source":page,"license":lic,"category":cat,"use":use,"format":"ZIP (GLB/glTF/FBX/OBJ atau OGG)"})
def oga(slug,cat,use):
    page=f"https://opengameart.org/content/{slug}"; html=curl_text(page)
    lic="CC0" if re.search(r'cc0',html,re.I) else "CEK MANUAL"
    files=re.findall(r'href="(https://opengameart.org/sites/default/files/[^"]+)" type="[^"]*length=(\d+)"',html)
    if not files: files=[(u,"") for u in re.findall(r'href="(https://opengameart.org/sites/default/files/[^"]+\.(?:zip|blend|flac|ogg|wav|mp3|7z|svg))"',html) if "/css/" not in u and "audio_preview" not in u]
    seen=set()
    for url,_ in files:
        if url in seen: continue
        seen.add(url); fn=urllib.parse.unquote(url.split("/")[-1])
        download(url,ROOT/cat/f"oga-{slug}"/fn,{"name":f"OpenGameArt {slug}: {fn}","source":page,"license":lic,"category":cat,"use":use,"format":fn.rsplit('.',1)[-1].upper()})
def polyhaven_model(mid,cat,use,res="2k"):
    data=json.loads(curl_text(f"https://api.polyhaven.com/files/{mid}")); g=data["gltf"][res]["gltf"]
    base=ROOT/cat/f"polyhaven-{mid}-{res}"
    download(g["url"],base/pathlib.Path(urllib.parse.urlparse(g["url"]).path).name,{"name":f"Poly Haven {mid} {res} glTF","source":f"https://polyhaven.com/a/{mid}","license":"CC0 1.0","category":cat,"use":use,"format":f"glTF+bin+JPG {res.upper()}"})
    for rel,info in g.get("include",{}).items():
        download(info["url"],base/rel,{"name":f"Poly Haven {mid} {res} include {rel}","source":f"https://polyhaven.com/a/{mid}","license":"CC0 1.0","category":cat,"use":use+" (pendukung glTF)","format":rel.rsplit('.',1)[-1].upper()})
def polyhaven_texture(mid,use,res="4k"):
    data=json.loads(curl_text(f"https://api.polyhaven.com/files/{mid}"))
    for mapname in ["Diffuse","nor_gl","Rough","arm","Displacement"]:
        if mapname not in data or res not in data[mapname]: continue
        info=data[mapname][res].get("jpg")
        if not info: continue
        fn=pathlib.Path(urllib.parse.urlparse(info["url"]).path).name
        download(info["url"],ROOT/"textures"/f"polyhaven-{mid}-{res}"/fn,{"name":f"Poly Haven tekstur {mid} {mapname} {res}","source":f"https://polyhaven.com/a/{mid}","license":"CC0 1.0","category":"textures","use":use,"format":f"JPG PBR {res.upper()} {mapname}"})
def polyhaven_hdri(mid,use,res="4k"):
    data=json.loads(curl_text(f"https://api.polyhaven.com/files/{mid}")); info=data["hdri"][res]["hdr"]
    fn=pathlib.Path(urllib.parse.urlparse(info["url"]).path).name
    download(info["url"],ROOT/"hdri"/fn,{"name":f"Poly Haven HDRI {mid} {res}","source":f"https://polyhaven.com/a/{mid}","license":"CC0 1.0","category":"hdri","use":use,"format":f"HDR equirect {res.upper()}"})
def ambientcg(aid,use,attr="2K-JPG"):
    data=json.loads(curl_text(f"https://ambientcg.com/api/v2/full_json?id={aid}&include=downloadData")); a=data["foundAssets"][0]
    ds=a["downloadFolders"]["default"]["downloadFiletypeCategories"]["zip"]["downloads"]
    sel=[d for d in ds if d["attribute"]==attr] or ds[:1]; d=sel[0]
    download(d["fullDownloadPath"],ROOT/"textures"/d["fileName"],{"name":f"ambientCG {a['displayName']} ({aid}) {attr}","source":f"https://ambientcg.com/a/{aid}","license":"CC0 1.0","category":"textures","use":use,"format":f"ZIP JPG PBR {attr}"})
def github_zip(repo,cat,use):
    info=json.loads(curl_text(f"https://api.github.com/repos/{repo}")); branch=info.get("default_branch","main")
    download(f"https://codeload.github.com/{repo}/zip/refs/heads/{branch}",ROOT/cat/(repo.split("/")[-1]+".zip"),{"name":f"GitHub resmi {repo}","source":f"https://github.com/{repo}","license":"CC0 1.0 (cek LICENSE di zip)","category":cat,"use":use,"format":"ZIP repo (FBX/glTF/OBJ)"})
if __name__=="__main__":
    kenney("watercraft-kit","ships","45 kapal: ocean liner x2 (pesiar), sailboat x2 (yacht), tug x3, tow x2, speedboat x10 (patroli/SAR), fishing, cargo x3, kontainer; basis 14-18 varian armada, reskin PBR")
    kenney("pirate-kit","ships","kapal layar, dermaga, pulau, tong; props pelabuhan tua/pulau")
    polyhaven_model("ship_pinnace","ships","perahu fotorealistik referensi material kayu/dek")
    polyhaven_model("dutch_ship_medium","ships","kapal besar fotorealistik referensi lambung/rigging")
    kenney("mini-characters","characters","karakter mini beranimasi penumpang/kru latar")
    kenney("city-kit-industrial","props","bangunan industri/gudang pelabuhan")
    kenney("city-kit-roads","props","jalan/lampu/rambu pelabuhan")
    kenney("car-kit","props","kendaraan darat pelabuhan")
    kenney("nature-kit","props","pohon/batu/alam pulau")
    kenney("furniture-kit","props","furnitur kabin/kantor")
    for mid,use in [("modular_wooden_pier","dermaga kayu modular fotorealistik"),("overhead_crane","crane industri basis crane pelabuhan"),("ocean_buoy","pelampung laut"),("lifebuoy","pelampung penyelamat"),("Barrel_01","tong/barrel"),("wooden_crate_01","peti kayu kargo"),("street_lamp_01","lampu pelabuhan"),("modular_factory_facade","fasad gudang modular"),("concrete_road_barrier","pembatas beton dermaga"),("old_tyre","ban fender dermaga"),("flood_lights","lampu sorot pelabuhan"),("modular_chainlink_fence","pagar pelabuhan"),("life_jacket","jaket pelampung"),("metal_jerrycan","jeriken bahan bakar"),("hand_truck","troli kargo")]:
        try: polyhaven_model(mid,"props",use)
        except Exception as e: print("fail",mid,e,flush=True)
    for mid,use in [("rusty_metal_04","baja kapal berkarat"),("container_side","sisi kontainer"),("corrugated_iron","seng gelombang gudang"),("rusty_corrugated_iron","seng berkarat"),("metal_plate","plat baja dek"),("concrete_floor_worn_001","beton dermaga aus"),("asphalt_02","aspal pelabuhan"),("coast_sand_01","pasir pantai"),("grass_ground","rumput pulau"),("wood_floor_deck","dek kayu"),("clay_roof_tiles","atap rumah pulau"),("dark_rock","batu pulau")]:
        try: polyhaven_texture(mid,use)
        except Exception as e: print("fail",mid,e,flush=True)
    ambientcg("Metal063","baja berkarat lambung","4K-JPG")
    for aid,use in [("Rust009","karat berat"),("Concrete034","beton dermaga"),("Asphalt031","aspal"),("CorrugatedSteel007A","baja gelombang kontainer"),("Planks037A","papan kayu dek"),("Grass004","rumput"),("Rock058","batu"),("MetalWalkway014","walkway baja dek")]:
        try: ambientcg(aid,use)
        except Exception as e: print("fail",aid,e,flush=True)
    for mid,use in [("kloofendal_48d_partly_cloudy_puresky","siang cerah berawan sebagian"),("simons_town_harbour","siang pelabuhan"),("small_harbour_sunset","senja pelabuhan"),("venice_sunset","senja perairan"),("qwantani_night_puresky","malam cerah"),("kloofendal_overcast_puresky","berawan/mendung")]:
        try: polyhaven_hdri(mid,use)
        except Exception as e: print("fail",mid,e,flush=True)
    for slug,use in [("impact-sounds","benturan logam/kayu"),("interface-sounds","UI radar/menu"),("music-jingles","jingle menu"),("rpg-audio","pintu/derit kabin"),("ui-audio","UI")]:
        kenney(slug,"audio",use)
    oga("beach-ocean-waves","audio","ombak pantai CC0 FLAC")
    oga("water-waves","audio","ombak CC0 FLAC")
    oga("rain-loopable","audio","hujan loopable CC0")
    oga("ambient-bird-sounds","audio","burung ambience pelabuhan")
    oga("sea-and-river-wave-sounds","audio","ombak laut CC0")
    # bridge + wikimedia (subset yang dipakai game; lihat prepare_assets.py)
    for mid,use in [("seadogs_compass","kompas bridge"),("binoculars","teropong bridge"),("classic_laptop","laptop konsol navigasi"),("Television_01","layar radar/ECDIS bridge"),("metal_office_desk","meja konsol bridge"),("ArmChair_01","kursi nakhoda"),("bar_chair_round_01","kursi tinggi bridge"),("vintage_radio_transceiver","radio kapal"),("Megaphone_01","megafon"),("portable_searchlight","lampu sorot kapal"),("desk_lamp_arm_01","lampu chart"),("binder_notebook","logbook"),("wall_clock","jam bridge"),("spinning_wheel_01","roda kayu prop kemudi klasik (cek bentuk)"),("Sofa_01","sofa lounge pesiar/feri"),("dining_table","meja restoran feri/pesiar"),("outdoor_table_chair_set_01","meja-kursi dek pesiar")]:
        try: polyhaven_model(mid,"props/bridge",use)
        except Exception as e: print("fail",mid,e,flush=True)
    oga("ship-steering-helm-vectorsprite","props/bridge","roda kemudi kapal SVG CC0 UI/referensi helm")
    wiki=[("Blümlisalp Horn.ogg","CC0 1.0","https://upload.wikimedia.org/wikipedia/commons/2/28/Bl%C3%BCmlisalp_Horn.ogg","klakson kapal"),
    ("Fog signal Bremerhaven.ogg","CC0 1.0","https://upload.wikimedia.org/wikipedia/commons/1/19/Fog_signal_Bremerhaven.ogg","foghorn pelabuhan"),
    ("Cruise ship Albatros ship horn.ogg","CC0 1.0","https://upload.wikimedia.org/wikipedia/commons/0/07/Cruise_ship_Albatros_ship_horn.ogg","klakson pesiar"),
    ("Original foghorn at East Brother Island Lighthouse.ogg","CC0 1.0","https://upload.wikimedia.org/wikipedia/commons/1/14/Original_foghorn_at_East_Brother_Island_Lighthouse.ogg","foghorn mercusuar"),
    ("Western Gull Golden Gate National Recreation Area.ogg","Public domain","https://upload.wikimedia.org/wikipedia/commons/9/96/Western_Gull_Golden_Gate_National_Recreation_Area.ogg","camar"),
    ("Gulls above the street at dawn.ogg","Public domain","https://upload.wikimedia.org/wikipedia/commons/4/4e/Gulls_above_the_street_at_dawn.ogg","camar fajar"),
    ("Rain and thunder (1).ogg","Public domain","https://upload.wikimedia.org/wikipedia/commons/b/bb/Rain_and_thunder_%281%29.ogg","hujan+guntur"),
    ("WWS IcebreakerKunashipsengine.ogg","CC BY 4.0 Work With Sounds/Torsten Nilsson via Wikimedia Commons","https://upload.wikimedia.org/wikipedia/commons/7/7a/WWS_IcebreakerKunashipsengine.ogg","mesin diesel kapal"),
    ("WWS CombustionengineAndoriaS301D.ogg","CC BY 4.0 Work With Sounds via Wikimedia Commons","https://upload.wikimedia.org/wikipedia/commons/4/4f/WWS_CombustionengineAndoriaS301D.ogg","mesin diesel"),
    ("WWS IcebreakerKunashipssiren.ogg","CC BY 4.0 Work With Sounds via Wikimedia Commons","https://upload.wikimedia.org/wikipedia/commons/4/40/WWS_IcebreakerKunashipssiren.ogg","sirene kapal")]
    for name,lic,url,use in wiki:
        download(url,ROOT/"audio"/"wikimedia"/name.replace(" ","_"),{"name":f"Wikimedia {name}","source":f"https://commons.wikimedia.org/wiki/File:{name.replace(' ','_')}","license":lic,"category":"audio","use":use,"format":"OGG"})
    (ROOT/"download-log.json").write_text(json.dumps(LOG,indent=1,ensure_ascii=False))
    print("TOTAL",len(LOG),sum(e.get("size",0) for e in LOG))
    for e in LOG:
        if "FAIL" in str(e.get("status")) or "ERROR" in str(e.get("status")): print("BAD",e)
