import { Chapter, Track } from "@dewey/client"

export interface Section {
  number: number
  title: string
  startMs: number
  durationMs: number
}

// The player asks for the chapters on every position update, so each book's are converted once.
const converted = new WeakMap<Chapter[], Section[]>()

export const chapterSections = (chapters: Chapter[]): Section[] => {
  let sections = converted.get(chapters)
  if (!sections) {
    sections = chapters.map((chapter, index) => ({
      number: index + 1,
      title: chapter.title ?? `Chapter ${index + 1}`,
      startMs: chapter.startMs,
      durationMs: chapter.endMs - chapter.startMs,
    }))
    converted.set(chapters, sections)
  }
  return sections
}

export const trackSections = (tracks: Track[], title = (track: Track) => track.title): Section[] => {
  let startMs = 0
  return tracks.map(track => {
    const section = { number: track.trackNr, title: title(track), startMs, durationMs: track.durationMs }
    startMs += track.durationMs
    return section
  })
}

export const locateSection = (sections: Section[], positionMs: number): number => {
  let index = 0
  while (index < sections.length - 1 && sections[index + 1].startMs <= positionMs) index++
  return index
}

export const locateChapter = (book: { chapters: Chapter[] }, positionMs: number) => {
  const chapters = chapterSections(book.chapters)
  const index = locateSection(chapters, positionMs)
  return { index, chapter: chapters[index], count: chapters.length }
}
