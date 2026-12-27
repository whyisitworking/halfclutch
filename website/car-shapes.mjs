// Writes down what car.js draws, stroke by stroke, for the app's CarSceneTest: node website/car-shapes.mjs
// Run it again whenever car.js changes; the app's CarScene must then follow.
import { readFileSync, writeFileSync } from 'node:fs'
import { gzipSync } from 'node:zlib'

const here = new URL('.', import.meta.url)
const DAY = { p: '#F3EFE6', i: '#14181A', s: '#48483F', r: '#D9381E', m: '#D8D3C6', b: '#4D7690', clear: 'rgba(243,239,230,0)' }
let out = []
const rgb = c => c[0] == '#' ? [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16)) : c.match(/[\d.]+/g).slice(0, 3).map(Number)
const n = x => String(Math.round(x * 100) / 100)

function recorder(tag) {
  let path = []
  const write = (kind, colour, alpha, width) => {
    const p = path.filter(c => c.pts.length > 2)
    if (p.length && alpha > 0) out.push([tag + kind, rgb(colour).join(','), alpha.toFixed(4), n(width), p.map(c => (c.closed ? 'z' : 'o') + c.pts.map(n).join(',')).join(' ')].join('|'))
  }
  const own = {
    globalAlpha: 1, lineWidth: 1, canvas: { width: 0, height: 0 },
    beginPath() { path = [] }, moveTo(x, y) { path.push({ pts: [x, y] }) }, lineTo(x, y) { path.at(-1).pts.push(x, y) }, closePath() { path.at(-1).closed = true },
    fill() { write('f', own.fillStyle, own.globalAlpha, 0) }, stroke() { write('s', own.strokeStyle, own.globalAlpha, own.lineWidth) },
    drawImage() { out.push('body|' + own.globalAlpha.toFixed(4)) },
    arc(x, y, r) { out.push(`knob|${n(x)},${n(y)}`) }, fillText(t) { out.push('says|' + t) },
    getTransform: () => ({ a: 2 }), createLinearGradient: () => ({ addColorStop() {} }),
    fillRect() {}, clearRect() {}, setTransform() {}, save() {}, restore() {}, rect() {}, clip() {},
  }
  return own
}

globalThis.document = { createElement: () => ({ getContext: () => recorder('b') }) }
const source = readFileSync(new URL('car.js', here), 'utf8').replace('return{views:', 'return{now,st,to(z){u=z;goal=null;sheetOf=""},views:')
const CAR = new Function(source + ';return CAR')()

const POSES = {
  pulling: [{ gear: 2, clutch: 0, brake: 0, pedal: .6, load: .7, rpm: 2100 }, { clutch: 0, brake: 0, lever: [-1, -1], crank: 7.9, swept: .5, hot: .8, wheel: 1.3, dist: 12.7 }],
  changing: [{ gear: 0, clutch: 1, brake: 1, pedal: 0, load: 0, rpm: 1300 }, { clutch: 1, brake: 1, lever: [0, .4], crank: 10.2, swept: .1, hot: .02, wheel: 4, dist: 3.1 }],
}
for (const [name, [now, st]] of Object.entries(POSES)) for (const at of [0, .5, 1, 2, 2.4, 2.74]) {
  out.push(`scene|${name}|${at}`)
  Object.assign(CAR.now, now); Object.assign(CAR.st, st); CAR.to(at)
  const from = out.length
  CAR.draw(recorder(''), DAY)
  if (name != 'pulling' || at != 1 && at != 2.4) out = out.filter((l, i) => i < from || !/^b[fs]\|/.test(l)) // the body does not move with the pose
}
const file = new URL('../cardiag-app/ui/src/test/resources/car-shapes.txt.gz', here)
writeFileSync(file, gzipSync(out.join('\n'), { level: 9 }))
console.log(out.length, 'lines,', readFileSync(file).length, 'bytes')
