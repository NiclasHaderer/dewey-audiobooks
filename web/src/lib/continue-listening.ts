import { pluralize } from "@dewey/utils/utils"

const options = [
  { value: 2, label: "2 weeks" },
  { value: 4, label: "4 weeks" },
  { value: 8, label: "8 weeks" },
  { value: 12, label: "12 weeks" },
  { value: 26, label: "6 months" },
  { value: 52, label: "1 year" },
]

// The API takes any number of weeks, so one that is not offered is listed too, or the select could not show it
export const continueListeningOptions = (weeks: number) =>
  options.some(({ value }) => value === weeks)
    ? options
    : [...options, { value: weeks, label: pluralize(weeks, "week") }].sort((a, b) => a.value - b.value)
