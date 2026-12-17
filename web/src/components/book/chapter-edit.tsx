import { cn } from "cn"
import { CrosshairIcon, PlayIcon, PlusIcon, RotateCcwIcon, Trash2Icon } from "lucide-react"
import { FC, useState } from "react"
import { BookDetailed, BookUpdate, ChapterMark } from "@dewey/client"
import { Button } from "@dewey/components/ui/button"
import { Input } from "@dewey/components/ui/input"
import { FormContext } from "@dewey/hooks/use-form"
import { bookPositionMs, playback, usePlayback } from "@dewey/playback"

const pad = (value: number) => value.toString().padStart(2, "0")

const formatStart = (ms: number) => {
  const totalSeconds = Math.floor(ms / 1000)
  const time = `${Math.floor(totalSeconds / 3600)}:${pad(Math.floor(totalSeconds / 60) % 60)}:${pad(totalSeconds % 60)}`
  return ms % 1000 ? `${time}.${(ms % 1000).toString().padStart(3, "0")}` : time
}

const parseStart = (text: string) => {
  if (!/^(?:(?:\d+:)?\d+:)?\d+(?:\.\d{1,3})?$/.test(text.trim())) return NaN
  const units = text.trim().split(":").map(Number)
  if (units.slice(1).some(unit => unit >= 60)) return NaN
  return Math.round(units.reduce((total, unit) => total * 60 + unit, 0) * 1000)
}

export const chapterMarks = (book: BookDetailed): ChapterMark[] =>
  book.chapters.map(({ title, startMs }) => ({ title, startMs }))

export const validateChapters = (durationMs: number) => (chapters: ChapterMark[] | undefined) => {
  if (!chapters) return
  const invalid = chapters.findIndex(chapter => Number.isNaN(chapter.startMs))
  if (invalid >= 0) return `Chapter ${invalid + 1} needs a start like 1:02:03`
  const unordered = chapters.findIndex((chapter, index) => index > 0 && chapter.startMs <= chapters[index - 1].startMs)
  if (unordered >= 0) return `Chapter ${unordered + 1} has to start after chapter ${unordered}`
  if (chapters[chapters.length - 1].startMs >= durationMs)
    return `Chapter ${chapters.length} starts after the book ends at ${formatStart(durationMs)}`
}

// Keeps what is typed while it does not parse, and follows the value when a row moves or gets the playback position.
const StartInput: FC<{ value: number; isDisabled: boolean; onChange: (ms: number) => void; label: string }> = ({
  value,
  isDisabled,
  onChange,
  label,
}) => {
  const [text, setText] = useState(() => formatStart(value))
  const parsed = parseStart(text)
  const shown = parsed === value || (Number.isNaN(parsed) && Number.isNaN(value)) ? text : formatStart(value)

  return (
    <Input
      aria-label={label}
      value={shown}
      disabled={isDisabled}
      inputMode="decimal"
      aria-invalid={Number.isNaN(value) || undefined}
      onChange={event => {
        setText(event.target.value)
        onChange(parseStart(event.target.value))
      }}
      onBlur={() => !Number.isNaN(value) && setText(formatStart(value))}
      className="w-28 shrink-0 tabular-nums"
    />
  )
}

export const ChapterEdit: FC<{ form: FormContext<BookUpdate>; book: BookDetailed }> = ({ form, book }) => {
  const isPlayingBook = usePlayback(s => s.book?.id === book.id)
  const chapters = form.fields.chapters
  const unlocking = form.fields.unlock?.includes("CHAPTERS") ?? false
  const error = form.errors.chapters?.[0]

  const setChapters = (next: ChapterMark[]) => form.setFields({ chapters: next })
  const update = (index: number, change: Partial<ChapterMark>) =>
    chapters && setChapters(chapters.map((chapter, i) => (i === index ? { ...chapter, ...change } : chapter)))

  const add = () => {
    if (!chapters) return
    const last = chapters[chapters.length - 1]
    const startMs = isPlayingBook
      ? Math.round(bookPositionMs())
      : Math.round((last.startMs + book.durationMs) / 2 / 1000) * 1000
    const index = chapters.findIndex(chapter => chapter.startMs > startMs)
    const at = index < 0 ? chapters.length : index
    setChapters([...chapters.slice(0, at), { title: null, startMs }, ...chapters.slice(at)])
  }

  if (unlocking || !chapters)
    return (
      <div className="text-muted-foreground flex flex-col items-center gap-3 py-10 text-center text-sm">
        The chapters will be read from the files again when you save.
        <Button
          variant="outline"
          onPress={() =>
            form.setFields({
              chapters: chapterMarks(book),
              unlock: form.fields.unlock?.filter(field => field !== "CHAPTERS"),
            })
          }
        >
          Keep the current chapters
        </Button>
      </div>
    )

  return (
    <div className="flex min-h-0 flex-1 flex-col gap-3">
      <ol className="-m-1 flex min-h-0 flex-1 flex-col gap-1.5 overflow-y-auto p-1">
        {chapters.map((chapter, index) => (
          <li key={index} className="flex items-center gap-1.5">
            <span className="text-muted-foreground w-6 shrink-0 text-right text-xs tabular-nums">{index + 1}</span>
            <StartInput
              label={`Start of chapter ${index + 1}`}
              value={chapter.startMs}
              isDisabled={index === 0}
              onChange={startMs => update(index, { startMs })}
            />
            <Input
              aria-label={`Title of chapter ${index + 1}`}
              placeholder={`Chapter ${index + 1}`}
              value={chapter.title ?? ""}
              onChange={event => update(index, { title: event.target.value || null })}
              className="min-w-0 grow"
            />
            <Button
              variant="ghost"
              size="icon"
              aria-label={`Play chapter ${index + 1}`}
              isDisabled={Number.isNaN(chapter.startMs)}
              onPress={() => void playback.play(book, { at: chapter.startMs })}
            >
              <PlayIcon />
            </Button>
            {isPlayingBook ? (
              <Button
                variant="ghost"
                size="icon"
                aria-label={`Start chapter ${index + 1} at the playback position`}
                isDisabled={index === 0}
                onPress={() => update(index, { startMs: Math.round(bookPositionMs()) })}
              >
                <CrosshairIcon />
              </Button>
            ) : null}
            <Button
              variant="ghost"
              size="icon"
              aria-label={`Remove chapter ${index + 1}`}
              isDisabled={chapters.length === 1}
              onPress={() => setChapters(chapters.filter((_, i) => i !== index))}
              className="hover:text-destructive"
            >
              <Trash2Icon />
            </Button>
          </li>
        ))}
      </ol>
      <p className={cn("text-destructive min-h-[1lh] text-xs", !error && "invisible")}>{error}</p>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button variant="outline" onPress={add}>
          <PlusIcon /> {isPlayingBook ? "Add at playback position" : "Add chapter"}
        </Button>
        {book.locked.includes("CHAPTERS") ? (
          <Button
            variant="ghost"
            onPress={() => form.setFields({ chapters: undefined, unlock: [...(form.fields.unlock ?? []), "CHAPTERS"] })}
          >
            <RotateCcwIcon /> Use the files' chapters
          </Button>
        ) : null}
      </div>
    </div>
  )
}
