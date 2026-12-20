import * as fs from "node:fs"
import * as path from "node:path"
import { fileURLToPath } from "node:url"

const stylesFile = path.join(path.dirname(fileURLToPath(import.meta.url)), "src/styles/globals.css")

const hex = (channel: number) =>
  Math.round(Math.min(1, Math.max(0, channel)) * 255)
    .toString(16)
    .padStart(2, "0")

const gamma = (linear: number) => (linear <= 0.0031308 ? 12.92 * linear : 1.055 * linear ** (1 / 2.4) - 0.055)

// Android colors and the web manifest only take sRGB hex, so OKLCH goes through OKLab to linear sRGB.
const oklchToHex = (lightness: number, chroma: number, hue: number) => {
  const a = chroma * Math.cos((hue * Math.PI) / 180)
  const b = chroma * Math.sin((hue * Math.PI) / 180)
  const l = (lightness + 0.3963377774 * a + 0.2158037573 * b) ** 3
  const m = (lightness - 0.1055613458 * a - 0.0638541728 * b) ** 3
  const s = (lightness - 0.0894841775 * a - 1.291485548 * b) ** 3
  const red = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
  const green = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
  const blue = -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s
  return `#${[red, green, blue].map(channel => hex(gamma(channel))).join("")}`
}

const toHex = (color: string) => {
  if (/^#[0-9a-f]{6}$/i.test(color)) return color.toLowerCase()
  const oklch = color.match(/^oklch\(([\d.]+) ([\d.]+) ([\d.]+)\)$/)
  if (!oklch) throw new Error(`${color} in ${stylesFile} is neither #rrggbb nor oklch(l c h)`)
  return oklchToHex(Number(oklch[1]), Number(oklch[2]), Number(oklch[3]))
}

const pair = fs.readFileSync(stylesFile, "utf-8").match(/--background: light-dark\((oklch\([^)]*\)|#\w+), ([^;]+)\);/)
if (!pair) throw new Error(`${stylesFile} sets no --background: light-dark(light, dark)`)

export const APP_BACKGROUND = { light: toHex(pair[1]), dark: toHex(pair[2]) }
