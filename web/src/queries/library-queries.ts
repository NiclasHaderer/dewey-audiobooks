import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, PartialUpdateLibrary, UUID, UpdateLibrary } from "@dewey/client"
import { runtime } from "@dewey/runtime"
import { invalidates, queries } from "./query-definitions"

export const useLibraries = () => useQuery(queries.libraries)

export const useLibrary = (libraryId: UUID | undefined) =>
  useQuery({ ...queries.libraries, select: libraries => libraries.find(library => library.id === libraryId) })

export const useCreateLibrary = () =>
  useMutation({
    meta: { action: "create the library", invalidates: invalidates.membership },
    mutationFn: (library: UpdateLibrary) => Api.createLibrary(library),
  })

export const useUpdateLibrary = () =>
  useMutation({
    meta: { action: "save the library", invalidates: invalidates.membership },
    mutationFn: ({ id, library }: { id: UUID; library: PartialUpdateLibrary }) =>
      Api.updateLibrary({ libraryId: id }, library),
  })

export const useDeleteLibrary = () =>
  useMutation({
    meta: { action: "delete the library", invalidates: [...invalidates.membership, ...invalidates.playState] },
    mutationFn: (id: UUID) => Api.deleteLibrary({ libraryId: id }),
    // The browse tab may still show the deleted library.
    onSuccess: () => runtime.navigation.closeTab("browse"),
  })
