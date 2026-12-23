import type { Chapter, Track } from "@dewey/client"

export interface Section {
  number: number
  title: string
  startMs: number
  durationMs: number
}

export const chapterTitle = (chapter: Chapter, index: number) => chapter.title ?? `Chapter ${index + 1}`

export const chapterSections = (chapters: Chapter[]): Section[] =>
  chapters.map((chapter, index) => ({
    number: index + 1,
    title: chapterTitle(chapter, index),
    startMs: chapter.startMs,
    durationMs: chapter.endMs - chapter.startMs,
  }))

export const trackSections = (tracks: Track[], title = (track: Track) => track.title): Section[] => {
  let startMs = 0
  return tracks.map(track => {
    const section = { number: track.trackNr, title: title(track), startMs, durationMs: track.durationMs }
    startMs += track.durationMs
    return section
  })
}

export const locateSection = (sections: { startMs: number }[], positionMs: number): number => {
  let index = 0
  while (index < sections.length - 1 && sections[index + 1].startMs <= positionMs) index++
  return index
}

export const locateChapter = (book: { chapters: Chapter[] }, positionMs: number) => {
  const index = locateSection(book.chapters, positionMs)
  return { index, chapter: book.chapters[index], count: book.chapters.length }
}

export const trackStartMs = (tracks: Track[], index: number): number =>
  tracks.slice(0, index).reduce((sum, track) => sum + track.durationMs, 0)

export const locateTrack = (tracks: Track[], positionMs: number): { index: number; offsetMs: number } => {
  const index = locateSection(trackSections(tracks), positionMs)
  return { index, offsetMs: Math.max(0, positionMs) - trackStartMs(tracks, index) }
}
