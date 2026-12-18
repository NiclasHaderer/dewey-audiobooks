import { createHash } from "node:crypto"
import { readdirSync, readFileSync, writeFileSync } from "node:fs"
import path from "node:path"
import type { Plugin, ResolvedConfig } from "vite"
import { BUILD_MANIFEST, type BuildManifest } from "./src/client/build-version.ts"

// The Android app keeps its own copy of the pages and compares this file's version with the server's to know when to
// download the server's build, so the version changes exactly when any file does.
export const buildManifestPlugin = (): Plugin => {
  let config: ResolvedConfig
  return {
    name: "build-manifest",
    apply: "build",
    configResolved: resolved => void (config = resolved),
    closeBundle: {
      order: "post",
      handler: () => {
        const outDir = path.resolve(config.root, config.build.outDir)
        const files = readdirSync(outDir, { recursive: true, withFileTypes: true })
          .filter(entry => entry.isFile())
          .map(entry => path.relative(outDir, path.join(entry.parentPath, entry.name)).split(path.sep).join("/"))
          .filter(file => file !== BUILD_MANIFEST)
          .sort()
        const hash = createHash("sha256")
        for (const file of files)
          hash
            .update(file)
            .update("\0")
            .update(readFileSync(path.join(outDir, file)))
        const manifest: BuildManifest = { version: hash.digest("hex").slice(0, 16), files }
        writeFileSync(path.join(outDir, BUILD_MANIFEST), JSON.stringify(manifest))
      },
    },
  }
}
