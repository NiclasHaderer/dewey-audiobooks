import tailwindcss from "@tailwindcss/vite"
import { minimal2023Preset } from "@vite-pwa/assets-generator/config"
import react from "@vitejs/plugin-react"
import path from "node:path"
import { defineConfig } from "vite"
import { VitePWA } from "vite-plugin-pwa"
import { buildRoutesPlugin } from "./build-routes.ts"

const APP_BACKGROUND = "#29323e"
const onAppBackground = { resizeOptions: { background: APP_BACKGROUND, fit: "contain" as const } }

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
    tailwindcss(),
    react(),
    VitePWA({
      // A new build waits until the user taps reload or closes every window. Taking over on its own would drop the
      // precached chunks an open window still lazy-loads, so a page opened offline could not navigate anymore.
      registerType: "prompt",
      injectRegister: false,
      manifest: {
        id: "/",
        name: "Dewey Audiobooks",
        short_name: "Dewey",
        description: "Listen to your audiobook library, online or offline.",
        display: "standalone",
        background_color: APP_BACKGROUND,
        theme_color: APP_BACKGROUND,
      },
      pwaAssets: {
        image: "public/favicon.svg",
        preset: {
          ...minimal2023Preset,
          maskable: { ...minimal2023Preset.maskable, ...onAppBackground },
          apple: { ...minimal2023Preset.apple, ...onAppBackground },
        },
      },
      workbox: {
        globPatterns: ["**/*.{js,css,html,svg,woff2,json}"],
        navigateFallback: "/index.html",
        // The API answers for itself: offline data comes from the downloads, never from a copy the worker kept.
        navigateFallbackDenylist: [/^\/api\//],
      },
    }),
  ],
  server: {
    host: "0.0.0.0",
    proxy: {
      "/api": { target: `http://localhost:${process.env.DEWEY_PORT ?? 8080}`, ws: true },
    },
  },
})
