import { QueryClientProvider } from "@tanstack/react-query"
import { StrictMode } from "react"
import { RouterProvider } from "react-aria-components"
import { createRoot } from "react-dom/client"
import { navigate } from "wouter/use-browser-location"
import { queryClient } from "@dewey/client/query-client"
import { repaintOnReturn } from "@dewey/client/repaint-on-return"
import { Toaster } from "@dewey/components/ui/sonner.tsx"
import { Routes } from "@dewey/routes.tsx"
import { runtime } from "@dewey/runtime"
import { runtimeHost } from "@dewey/runtime-host"
import { followAppearance } from "@dewey/state/preferences"
import { UserDataProvider } from "@dewey/state/user-data"

repaintOnReturn()
followAppearance()

void runtime.start(runtimeHost).then(() =>
  createRoot(document.getElementById("root")!).render(
    <StrictMode>
      <UserDataProvider>
        <QueryClientProvider client={queryClient}>
          <RouterProvider navigate={to => navigate(to)}>
            <Routes />
            <Toaster
              position="top-center"
              mobileOffset={{ top: "calc(env(safe-area-inset-top) + 16px)" }}
              toastOptions={{ classNames: { toast: "cn-toast", description: "text-muted-foreground!" } }}
            />
          </RouterProvider>
        </QueryClientProvider>
      </UserDataProvider>
    </StrictMode>
  )
)
