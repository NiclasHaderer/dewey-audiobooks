import { Component, FC, ReactNode, Suspense, lazy, useCallback, useEffect, useState } from "react"
import { isNativeApp } from "@dewey/client/server"
import { Button } from "@dewey/components/ui/button"
import { isOnline, subscribeOnline } from "@dewey/hooks/online-status"

export type Loader<P> = () => Promise<{ default: FC<P> }>

// Keyed by loader. A view found here is rendered directly instead of through a fresh lazy(), which would suspend
// on every mount and make React hold back the reveal for its 300ms Suspense throttle on each navigation.
const resident = new WeakMap<object, FC<never>>()

// A page the service worker controls gets every module from its precache, and the app has them on disk, so only an
// uncontrolled web page has to wait for the network.
const reachable = () => isNativeApp || isOnline() || navigator.serviceWorker?.controller != null

export const preloadView = (load: Loader<never>) => {
  if (resident.has(load) || !reachable()) return
  void load().then(
    view => resident.set(load, view.default),
    () => undefined
  )
}

class LoadBoundary extends Component<{ fallback: ReactNode; children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    return this.state.failed ? this.props.fallback : this.props.children
  }
}

const LoadFailed: FC<{ retry: () => void }> = ({ retry }) => {
  useEffect(
    () =>
      subscribeOnline(() => {
        if (isOnline()) retry()
      }),
    [retry]
  )

  return (
    <div className="text-muted-foreground flex flex-col items-center gap-3 py-12 text-center text-sm">
      <p>{isOnline() ? "Could not load this view" : "Not available offline"}</p>
      <Button variant="outline" size="sm" onPress={retry}>
        Try again
      </Button>
    </div>
  )
}

export const lazyView = <P extends object>(
  load: Loader<P>,
  renderSkeleton?: (props: NoInfer<P>) => ReactNode
): FC<P> => {
  const whenReachable: Loader<P> = async () => {
    if (!resident.has(load) && !reachable()) throw new Error("Offline, refusing to request the module")
    const view = await load()
    resident.set(load, view.default)
    return view
  }

  return props => {
    const [state, setState] = useState(() => ({
      attempt: 0,
      View: (resident.get(load) as FC<P> | undefined) ?? lazy(whenReachable),
    }))

    const retry = useCallback(
      () => setState(previous => ({ attempt: previous.attempt + 1, View: lazy(whenReachable) })),
      []
    )

    return (
      <LoadBoundary key={state.attempt} fallback={<LoadFailed retry={retry} />}>
        <Suspense fallback={renderSkeleton?.(props)}>
          <state.View {...props} />
        </Suspense>
      </LoadBoundary>
    )
  }
}
