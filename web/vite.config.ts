import tailwindcss from "@tailwindcss/vite"
import react from "@vitejs/plugin-react"
import path from "node:path"
import { defineConfig } from "vite"
import { VitePWA } from "vite-plugin-pwa"
import { buildRoutesPlugin } from "./build-routes.ts"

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
        name: "Dewey Audiobooks",
        short_name: "Dewey",
        display: "standalone",
        background_color: "#29323e",
        theme_color: "#29323e",
        icons: [{ src: "/logo.svg", sizes: "any", type: "image/svg+xml" }],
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
