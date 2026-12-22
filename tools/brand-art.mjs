#!/usr/bin/env node
// Draws every QueuePilot brand drawable from one mark: the same two-tone tile as the web app's
// favicon (white play triangle, three pale queue lines, amber tile). The word "QueuePilot" is the
// app's own Outfit, turned into paths because a vector drawable cannot hold text.
//
//   NODE_PATH=/absolute/path/to/node_modules node tools/brand-art.mjs     (needs fontkit)
//
// It also writes docs/brand/*.svg with the same shapes, for a look in a browser.
import { createRequire } from 'node:module'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const require = createRequire(import.meta.url)
const fontkit = require('fontkit')
const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const res = join(root, 'android/app/src/main/res')

// The colors are TvTheme's; tools/theme_check.py checks the XML files against it.
const AMBER = '#D97706'
const LINES = '#FDE68A'
const WHITE = '#FFFFFF'
const PAGE = '#0B0F16'
const INK = '#EDF0F5'

const round = (value) => String(Math.round(value * 100) / 100)

/** The mark's shapes in its 24-unit square, moved to x, y at the given scale. */
const mark = (x, y, scale, hasTile = true) => {
  const at = (px, py) => `${round(x + px * scale)},${round(y + py * scale)}`
  const side = 24 * scale
  const r = 5.5 * scale
  const arc = (px, py) => `A${round(r)},${round(r)} 0 0 1 ${at(px, py)}`
  const tile = {
    d: `M${at(5.5, 0)}H${round(x + side - r)}${arc(24, 5.5)}V${round(y + side - r)}${arc(18.5, 24)}H${round(x + r)}${arc(0, 18.5)}V${round(y + r)}${arc(5.5, 0)}Z`,
    fill: AMBER
  }
  const play = {
    d: `M${at(5.3, 7.3)}L${at(11.2, 12)}L${at(5.3, 16.7)}Z`,
    fill: WHITE,
    stroke: WHITE,
    width: 1.1 * scale
  }
  const line = (py) => ({
    d: `M${at(13.6, py)}H${round(x + 18.9 * scale)}`,
    stroke: LINES,
    width: 1.85 * scale
  })
  return [...(hasTile ? [tile] : []), play, line(7.8), line(12), line(16.2)]
}

const font = fontkit
  .openSync(join(res, 'font/outfit_variable.ttf'))
  .getVariation({ wght: 600 })

/** "QueuePilot" with its capitals `capHeight` tall and its baseline at y. Returns its width too. */
const word = (x, y, capHeight) => {
  const run = font.layout('QueuePilot')
  const scale = capHeight / font.capHeight
  const tracking = -0.012 * font.unitsPerEm
  let pen = 0
  let d = ''
  run.glyphs.forEach((glyph, index) => {
    const place = run.positions[index]
    const names = { moveTo: 'M', lineTo: 'L', quadraticCurveTo: 'Q', bezierCurveTo: 'C', closePath: 'Z' }
    for (const { command, args } of glyph.path.commands) {
      const points = []
      for (let i = 0; i < args.length; i += 2) {
        const px = x + (pen + place.xOffset + args[i]) * scale
        points.push(`${round(px)},${round(y - (place.yOffset + args[i + 1]) * scale)}`)
      }
      d += names[command] + points.join(' ')
    }
    pen += place.xAdvance + tracking
  })
  return { shape: { d, fill: INK }, width: (pen - tracking) * scale }
}

const vector = (width, height, view, shapes, note) => {
  const paths = shapes.map(({ d, fill, stroke, width: w }) => {
    const attributes = [
      fill && `android:fillColor="${fill}"`,
      stroke && `android:strokeColor="${stroke}" android:strokeWidth="${round(w)}" android:strokeLineCap="round" android:strokeLineJoin="round"`,
      `android:pathData="${d}"`
    ]
    return `  <path ${attributes.filter(Boolean).join(' ')}/>`
  })
  return `<!-- ${note} Drawn by tools/brand-art.mjs; edit that script, not this file. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="${width}dp" android:height="${height}dp" android:viewportWidth="${round(view[0])}" android:viewportHeight="${round(view[1])}">
${paths.join('\n')}
</vector>
`
}

const svg = (view, shapes) =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${round(view[0])} ${round(view[1])}">${shapes
    .map(({ d, fill, stroke, width }) => `<path d="${d}" fill="${fill ?? 'none'}"${stroke ? ` stroke="${stroke}" stroke-width="${round(width)}" stroke-linecap="round" stroke-linejoin="round"` : ''}/>`)
    .join('')}</svg>\n`

const write = (path, text) => {
  mkdirSync(dirname(join(root, path)), { recursive: true })
  writeFileSync(join(root, path), text)
}
const drawable = 'android/app/src/main/res/drawable'

write(`${drawable}/queuepilot_mark.xml`, vector(24, 24, [24, 24], mark(0, 0, 1), 'The QueuePilot mark.'))

// The mark and the name on one line, 24 units tall, capitals centered on the tile.
const cap = 12.4
const name = word(30, 12 + cap / 2, cap)
const lockup = [...mark(0, 0, 1), name.shape]
const lockupWidth = 30 + name.width + 0.5
write(`${drawable}/queuepilot_lockup.xml`, vector(round(lockupWidth), 24, [lockupWidth, 24], lockup, 'The QueuePilot mark and name.'))
write('docs/brand/lockup.svg', svg([lockupWidth, 24], lockup))

// The launcher banner: Android TV asks for 320 x 180 dp with the name in it.
const scale = 2.45
const bannerLockupWidth = lockupWidth * scale
const left = (320 - bannerLockupWidth) / 2
const top = (180 - 24 * scale) / 2
const bannerName = word(left + 30 * scale, top + (12 + cap / 2) * scale, cap * scale)
const banner = [
  { d: 'M0,0H320V180H0Z', fill: PAGE },
  ...mark(left, top, scale),
  bannerName.shape
]
write(`${drawable}/banner.xml`, vector(320, 180, [320, 180], banner, 'The Android TV launcher banner.'))
write('docs/brand/banner.svg', svg([320, 180], banner))

// The adaptive icon's foreground: 108 units, everything inside the 66-unit safe circle.
const icon = mark(54 - 12 * 2.75, 54 - 12 * 2.75, 2.75, false)
write(`${drawable}/launcher_foreground.xml`, vector(108, 108, [108, 108], icon, 'The adaptive launcher icon\'s foreground, on the amber background color.'))
