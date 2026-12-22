import { Api, useSession } from "@dewey/client"
import { invalidate, queryClient } from "@dewey/client/query-client"
import { serverOrigin, serverUrl } from "@dewey/client/server"
import { authorizationHeader, authorizedFetch } from "@dewey/client/session"
import { playback } from "@dewey/playback"
import { seekTimeline, timeline, wholeBookSetting } from "@dewey/playback/timeline"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import type { Host } from "@dewey/runtime"
import { appSettings } from "@dewey/state/app-settings"
import { usePreferences } from "@dewey/state/preferences"

export const runtimeHost: Host = {
  server: {
    origin: serverOrigin,
    url: serverUrl,
    authorization: authorizationHeader,
    fetch: authorizedFetch,
    onSessionChange: useSession.subscribe,
    setBookProgress: Api.setBookProgress,
    apiVersion: Api.apiVersion,
    getApiVersion: Api.getApiVersion,
  },
  playback,
  timeline: {
    current: () => timeline(wholeBookSetting()),
    seek: seconds => seekTimeline(wholeBookSetting(), seconds),
    onSettingsChange: appSettings.subscribe,
  },
  library: {
    book: ({ libraryId, id }, { fresh } = { fresh: false }) =>
      queryClient.query({ ...queries.books.detail(libraryId, id), ...(fresh ? { staleTime: 0 } : {}) }),
    refreshBook: ({ libraryId, id }) => invalidate([queries.books.detail(libraryId, id).queryKey]),
    refreshContinueListening: () => invalidate(invalidates.continueListening),
    refreshPlayState: () => invalidate(invalidates.playState),
  },
  downloads: {
    wifiOnly: () => usePreferences.getState().downloadOnWifiOnly,
    onWifiOnlyChange: onChange =>
      usePreferences.subscribe(({ downloadOnWifiOnly }, previous) => {
        if (downloadOnWifiOnly !== previous.downloadOnWifiOnly) onChange(downloadOnWifiOnly)
      }),
  },
}
