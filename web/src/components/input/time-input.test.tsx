import { I18nProvider } from "react-aria-components"
import { renderToStaticMarkup } from "react-dom/server"
import { expect, test } from "vitest"
import { TimeInput } from "./time-input"

const shown = (value: string, locale: string) => {
  const html = renderToStaticMarkup(
    <I18nProvider locale={locale}>
      <TimeInput label="Time" value={value} onValue={() => undefined} />
    </I18nProvider>
  )
  return [...html.matchAll(/aria-valuetext="([^"]*)"/g)].map(match => match[1])
}

test("a time is shown the way the language writes it", () => {
  expect(shown("14:30", "en-US")).toEqual(["2 PM", "30", "PM"])
  expect(shown("14:30", "en-GB")).toEqual(["14", "30"])
})

test("an empty time has only empty parts", () => {
  expect(shown("", "en-GB")).toEqual(["Empty", "Empty"])
})
