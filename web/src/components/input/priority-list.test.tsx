import { renderToStaticMarkup } from "react-dom/server"
import { expect, test } from "vitest"
import { Form, useForm } from "@dewey/hooks/use-form"
import { moved } from "@dewey/utils/utils"
import { PriorityList } from "./priority-list"

const FormWith = ({ scanners }: { scanners: string[] }) => {
  const form = useForm({ scanners: scanners.map(name => ({ name })), combine: false })
  return (
    <Form form={form}>
      <PriorityList
        name="scanners"
        combineName="combine"
        title="File scanners"
        description="Read your files."
        options={[
          { name: "tags", label: "Tag scanner" },
          { name: "folders", label: "Folder scanner" },
        ]}
      />
    </Form>
  )
}

const render = (scanners: string[]) => renderToStaticMarkup(<FormWith scanners={scanners} />)
const rows = (html: string) => [...html.matchAll(/aria-label="Move ([\w ]+),/g)].map(match => match[1])

test("the order of the form is kept, not the order of the options", () => {
  expect(rows(render(["folders", "tags"]))).toEqual(["Folder scanner", "Tag scanner"])
})

test("scanners that are not used are listed last", () => {
  expect(rows(render(["folders"]))).toEqual(["Folder scanner", "Tag scanner"])
  expect(rows(render([]))).toEqual(["Tag scanner", "Folder scanner"])
})

test("a scanner the server does not know is shown by its name", () => {
  expect(rows(render(["gone"]))).toEqual(["gone", "Tag scanner", "Folder scanner"])
})

test("gaps can only be filled when there is a next one", () => {
  const isDisabled = (html: string) => / disabled=""/.test(html)
  expect(isDisabled(render(["folders", "tags"]))).toBe(false)
  expect(isDisabled(render(["folders"]))).toBe(true)
  expect(render(["folders"])).toContain("Fill missing metadata")
  expect(render(["folders"])).toContain("Why is this disabled?")
  expect(render(["folders", "tags"])).not.toContain("Why is this disabled?")
})

test("no label sits inside another one", () => {
  expect(render(["folders", "tags"])).not.toMatch(/<label(?:(?!<\/label>).)*<label/s)
})

test("an entry moves past its neighbour", () => {
  expect(moved(["a", "b", "c"], 2, 1)).toEqual(["a", "c", "b"])
  expect(moved(["a", "b", "c"], 0, 1)).toEqual(["b", "a", "c"])
})
