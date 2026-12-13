// Ekspor geometri Yard asli Storm Passage (web, Three.js) menjadi biner
// ringkas untuk aplikasi Android native. Jalankan dari repo native:
//
//   node tools/export-geometry.mjs [path-repo-web] [folder-output]
//
// Default: ../storm-passage -> assets/geo
// Memakai esbuild + three dari node_modules repo web (tidak ada dependensi
// baru di repo native). Format biner "SPG1" (little-endian):
//   char[4] magic, u32 vertexCount, u32 indexCount
//   per vertex 24 byte: pos 3xf32, normal 3xi8 (+1 pad),
//     albedo 3xu8 + roughness u8, metalness u8, lit i16 (=lit*100) di offset 22
//   index: u32[indexCount]
// Atribut sama seperti web: position/normal/albedo/surface(rough,metal,lit).
import { createRequire } from 'node:module'
import { mkdirSync, writeFileSync } from 'node:fs'
import { resolve, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = resolve(fileURLToPath(new URL('.', import.meta.url)))
const webDir = resolve(process.argv[2] ?? join(here, '..', '..', 'storm-passage'))
const outDir = resolve(process.argv[3] ?? join(here, '..', 'assets', 'geo'))
mkdirSync(outDir, { recursive: true })

const requireFromWeb = createRequire(join(webDir, 'package.json'))
const esbuild = requireFromWeb('esbuild')

const entry = `
import { buildShipParts, buildPropGeometry, SHIP_RADAR } from ${JSON.stringify(join(webDir, 'src/boat/ships.ts'))}
import { buildInteriorGeometry, buildWheelGeometry, buildLeverGeometry,
         buildNeedleGeometry, buildInteriorWiperGeometry, INTERIOR_LAYOUT, SHIP_EYE }
  from ${JSON.stringify(join(webDir, 'src/boat/interior.ts'))}
import { rotatingRadar } from ${JSON.stringify(join(webDir, 'src/boat/cabin.ts'))}
import { writeFileSync } from 'node:fs'
import { join } from 'node:path'

const outDir = ${JSON.stringify(outDir)}
const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v))

function writeMesh(name, geo) {
  const pos = geo.getAttribute('position')
  const nor = geo.getAttribute('normal')
  const alb = geo.getAttribute('albedo')
  const sur = geo.getAttribute('surface')
  const idx = geo.getIndex()
  const n = pos.count
  const header = 12
  const stride = 24
  const buf = Buffer.alloc(header + n * stride + idx.count * 4)
  buf.write('SPG1', 0, 'ascii')
  buf.writeUInt32LE(n, 4)
  buf.writeUInt32LE(idx.count, 8)
  for (let i = 0; i < n; i++) {
    const o = header + i * stride
    buf.writeFloatLE(pos.getX(i), o)
    buf.writeFloatLE(pos.getY(i), o + 4)
    buf.writeFloatLE(pos.getZ(i), o + 8)
    buf.writeInt8(Math.round(clamp(nor.getX(i), -1, 1) * 127), o + 12)
    buf.writeInt8(Math.round(clamp(nor.getY(i), -1, 1) * 127), o + 13)
    buf.writeInt8(Math.round(clamp(nor.getZ(i), -1, 1) * 127), o + 14)
    buf.writeUInt8(Math.round(clamp(alb.getX(i), 0, 1) * 255), o + 16)
    buf.writeUInt8(Math.round(clamp(alb.getY(i), 0, 1) * 255), o + 17)
    buf.writeUInt8(Math.round(clamp(alb.getZ(i), 0, 1) * 255), o + 18)
    buf.writeUInt8(Math.round(clamp(sur.getX(i), 0, 1) * 255), o + 19)
    buf.writeUInt8(Math.round(clamp(sur.getY(i), 0, 1) * 255), o + 20)
    buf.writeInt16LE(Math.round(clamp(sur.getZ(i), -30, 30) * 100), o + 22)
  }
  const io = header + n * stride
  for (let i = 0; i < idx.count; i++) buf.writeUInt32LE(idx.getX(i), io + i * 4)
  writeFileSync(join(outDir, name + '.spg'), buf)
  console.log(name, 'verts=' + n, 'tris=' + idx.count / 3, 'bytes=' + buf.length)
}

const ships = ['patrol', 'trawler', 'sar', 'tug', 'container', 'research']
for (const id of ships) {
  const parts = buildShipParts(id)
  writeMesh('ship_' + id + '_hull', parts.hull)
  writeMesh('ship_' + id + '_cabin', parts.cabin)
  writeMesh('interior_' + id, buildInteriorGeometry(id))
}
writeMesh('wheel', buildWheelGeometry())
writeMesh('lever', buildLeverGeometry())
writeMesh('needle', buildNeedleGeometry())
writeMesh('wiper', buildInteriorWiperGeometry())
writeMesh('radar', rotatingRadar())
for (const kind of ['lifeboat','buoyRed','buoyGreen','lighthouse','dock','platform','crate','anomaly'])
  writeMesh('prop_' + kind, buildPropGeometry(kind))

const layout = { ships: {}, panelTilt: 0.42, wheelTilt: 0.3 }
for (const id of ships)
  layout.ships[id] = { eye: SHIP_EYE[id], radar: SHIP_RADAR[id], ...INTERIOR_LAYOUT[id] }
writeFileSync(join(outDir, 'layout.json'), JSON.stringify(layout, null, 1))
console.log('layout.json written')
`

const result = await esbuild.build({
  stdin: { contents: entry, resolveDir: webDir, loader: 'ts' },
  bundle: true,
  platform: 'node',
  format: 'esm',
  write: false,
  loader: { '.glsl': 'text' },
  logLevel: 'warning',
})
const code = result.outputFiles[0].text
const tmp = join(outDir, '.export-bundle.mjs')
writeFileSync(tmp, code)
await import(tmp)
import { rmSync } from 'node:fs'
rmSync(tmp)
console.log('Selesai ->', outDir)
