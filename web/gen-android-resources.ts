import * as fs from "node:fs"
import * as path from "node:path"
import { fileURLToPath } from "node:url"
import { APP_BACKGROUND } from "./app-background.ts"
import { APP_NAME } from "./src/app-name.ts"

const rootDir = path.dirname(fileURLToPath(import.meta.url))
const logoFile = path.join(rootDir, "public/favicon.svg")
const resDir = path.join(rootDir, "android/app/src/main/res")

type Point = { x: number; y: number }
type Circle = Point & { r: number }

const contains = (circle: Circle, point: Point) => Math.hypot(point.x - circle.x, point.y - circle.y) <= circle.r + 1e-9

const fromTwo = (a: Point, b: Point): Circle => ({
  x: (a.x + b.x) / 2,
  y: (a.y + b.y) / 2,
  r: Math.hypot(a.x - b.x, a.y - b.y) / 2,
})

const fromThree = (a: Point, b: Point, c: Point): Circle => {
  const d = 2 * (a.x * (b.y - c.y) + b.x * (c.y - a.y) + c.x * (a.y - b.y))
  const squared = (p: Point) => p.x * p.x + p.y * p.y
  const x = (squared(a) * (b.y - c.y) + squared(b) * (c.y - a.y) + squared(c) * (a.y - b.y)) / d
  const y = (squared(a) * (c.x - b.x) + squared(b) * (a.x - c.x) + squared(c) * (b.x - a.x)) / d
  return { x, y, r: Math.hypot(a.x - x, a.y - y) }
}

// The smallest circle around all points rests on two or three of them, so each point outside the circle so far has to
// lie on the next one.
const enclosingCircle = (points: Point[]): Circle => {
  let circle: Circle = { ...points[0], r: 0 }
  points.forEach((p, i) => {
    if (contains(circle, p)) return
    circle = { ...p, r: 0 }
    points.slice(0, i).forEach((q, j) => {
      if (contains(circle, q)) return
      circle = fromTwo(p, q)
      points.slice(0, j).forEach(s => {
        if (!contains(circle, s)) circle = fromThree(p, q, s)
      })
    })
  })
  return circle
}

const svg = fs.readFileSync(logoFile, "utf-8")
const polygons = [...svg.matchAll(/<polygon fill="(#[0-9a-f]{6})" points="([^"]+)"\/>/gi)]
if (polygons.length !== svg.match(/<polygon/g)!.length) throw new Error(`${logoFile} has polygons this cannot read`)

const points = polygons.flatMap(([, , list]) =>
  list
    .trim()
    .split(/\s+/)
    .map(point => {
      const [x, y] = point.split(",").map(Number)
      return { x, y }
    })
)
const circle = enclosingCircle(points)

const round = (value: number) => Number(value.toFixed(2))
const paths = polygons.map(([, fill, points]) => {
  const [first, ...rest] = points.trim().split(/\s+/)
  return `        <path android:fillColor="${fill}" android:pathData="M${first}L${rest.join(" ")}Z" />`
})

const drawable = (centerX: number, centerY: number, size: number) => {
  const viewport = round(size)
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from public/favicon.svg by gen-android-resources.ts -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="${viewport}"
    android:viewportHeight="${viewport}">
    <group
        android:translateX="${round(viewport / 2 - centerX)}"
        android:translateY="${round(viewport / 2 - centerY)}">
${paths.join("\n")}
    </group>
</vector>
`
}

const values = (entries: string) => `<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from src/app-name.ts and src/styles/globals.css by gen-android-resources.ts -->
<resources>
${entries}
</resources>
`

// A plain icon rather than an adaptive one, so launchers that show icons as they are draw no background behind it. The
// smallest circle around the logo fills the square, so a launcher that cuts icons to a circle clips nothing either.
fs.writeFileSync(path.join(resDir, "drawable/ic_launcher.xml"), drawable(circle.x, circle.y, 2 * circle.r))
// The splash screen cuts its icon to a circle two thirds its size, so the smallest circle around the logo fills that.
fs.writeFileSync(path.join(resDir, "drawable/splash_icon.xml"), drawable(circle.x, circle.y, 3 * circle.r))
fs.writeFileSync(
  path.join(resDir, "values/app.xml"),
  values(`    <string name="app_name">${APP_NAME}</string>
    <color name="app_background">${APP_BACKGROUND.light}</color>`)
)
fs.mkdirSync(path.join(resDir, "values-night"), { recursive: true })
fs.writeFileSync(
  path.join(resDir, "values-night/app.xml"),
  values(`    <color name="app_background">${APP_BACKGROUND.dark}</color>`)
)
