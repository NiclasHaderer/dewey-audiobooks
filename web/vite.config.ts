import tailwindcss from "@tailwindcss/vite"
import { minimal2023Preset } from "@vite-pwa/assets-generator/config"
import react from "@vitejs/plugin-react"
import path from "node:path"
import { defineConfig } from "vite"
import { VitePWA } from "vite-plugin-pwa"
import { APP_BACKGROUND } from "./app-background.ts"
import { buildManifestPlugin } from "./build-manifest.ts"
import { buildRoutesPlugin } from "./build-routes.ts"
import { APP_NAME } from "./src/app-name.ts"

const onAppBackground = { resizeOptions: { background: APP_BACKGROUND.dark, fit: "contain" as const } }

// https://vite.dev/config/
export default defineConfig({
  resolve: {
    alias: {
      "@dewey": path.resolve(import.meta.dirname, "src"),
      "@": path.resolve(import.meta.dirname, "src"),
    },
  },
  plugins: [
    buildRoutesPlugin(),
    { name: "app-name", transformIndexHtml: html => html.replace("%APP_NAME%", APP_NAME) },
    tailwindcss(),
    react(),
    VitePWA({
      // A new build waits until the user taps reload or closes every window. Taking over on its own would drop the
      // precached chunks an open window still lazy-loads, so a page opened offline could not navigate anymore.
      registerType: "prompt",
      injectRegister: false,
      strategies: "injectManifest",
      srcDir: "src",
      filename: "sw.ts",
      injectManifest: { globPatterns: ["**/*.{js,css,html,svg,woff2,json}"] },
      manifest: {
        id: "/",
        name: APP_NAME,
        short_name: "Dewey",
        description: "Listen to your audiobook library, online or offline.",
        display: "standalone",
        background_color: APP_BACKGROUND.dark,
        theme_color: APP_BACKGROUND.dark,
      },
      pwaAssets: {
        image: "public/favicon.svg",
        preset: {
          ...minimal2023Preset,
          maskable: { ...minimal2023Preset.maskable, ...onAppBackground },
          apple: { ...minimal2023Preset.apple, ...onAppBackground },
        },
      },
    }),
    buildManifestPlugin(),
  ],
  server: {
    host: "0.0.0.0",
    proxy: {
      "/api": { target: `http://localhost:${process.env.DEWEY_PORT ?? 8080}`, ws: true },
    },
  },
})
