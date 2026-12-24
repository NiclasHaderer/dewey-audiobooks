import * as nodeFs from "node:fs"
import * as path from "node:path"
import { fileURLToPath } from "node:url"
import type { Plugin } from "vite"

const __filename = fileURLToPath(import.meta.url)
const __dirname = path.dirname(__filename)
const rootDir = __dirname
const routesDir = `${rootDir}/src/app`

type Layout = { export: string; importPath: string; lazy: false }
type Page = { export: string; importPath: string; lazy: boolean }

type Expression = (expression: string) => string

const PARAM_TYPES = {
  uuid: {
    regex: "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
    type: "UUID",
    write: value => value,
    read: value => value,
  },
  string: { regex: "(?:\\w|-)+", type: "string", write: value => value, read: value => value },
  // Holds any character, slashes included. wouter runs decodeURI over the path before it matches, which would already
  // turn an encoded "%" back into a bare one, so the link encodes twice: decodeURI undoes exactly the outer layer and
  // decodeURIComponent the inner one, for every string.
  path: {
    regex: ".*",
    type: "string",
    write: value => `encodeURI(encodeURIComponent(${value}))`,
    read: value => `decodeURIComponent(${value})`,
  },
} satisfies Record<string, { regex: string; type: string; write: Expression; read: Expression }>

type ParamType = keyof typeof PARAM_TYPES

type SegmentType = ParamType | "literal"

type Segment = {
  ignored: false
  segmentType: SegmentType
  segmentRegex: string
  variableName: string
  optional: boolean
}

type IgnoredSegment = {
  ignored: true
}

type Path = {
  layout: Layout | null
  page: Page | null
  children: Paths
  parent: Path | null
} & (Segment | IgnoredSegment)

type Paths = {
  [folderPath: string]: Path
}

const listFolderContent = async (folderPath: string): Promise<{ files: string[]; directories: string[] }> => {
  const content = await nodeFs.promises.readdir(folderPath, { withFileTypes: true })
  const files = content.filter(item => item.isFile() && !item.name.startsWith(".")).map(item => item.name)
  const directories = content.filter(item => item.isDirectory()).map(item => item.name)
  return { files, directories }
}

const resolveExport = async (file: string): Promise<string> => {
  const fileContent = await nodeFs.promises.readFile(file, "utf-8")
  const exportMatch = fileContent.match(/export const ((?:\w|\d)+)/)
  if (!exportMatch) {
    throw new Error("Could not resolve export for " + file)
  }
  return exportMatch[1]
}

const getAtPath = (folderPath: string, rootPaths: Path): Path => {
  folderPath = folderPath.replace(routesDir, "")
  const segments = folderPath.split("/").filter(segment => segment !== "")
  for (let i = 0; i < segments.length; i++) {
    const segment = segments[i]
    rootPaths = rootPaths.children[segment]
  }
  return rootPaths
}

const insertPath = (folderPath: string, layout: Path["layout"], page: Path["page"], rootPaths: Path) => {
  folderPath = folderPath.replace(routesDir, "")
  const segments = folderPath.split("/").filter(segment => segment !== "")
  let localRoot = rootPaths
  for (const segment of segments) {
    if (!(segment in localRoot.children)) {
      localRoot.children[segment] = {
        layout: null,
        page: null,
        children: {},
        parent: localRoot,
        ...segmentToPath(segment),
      }
    }
    localRoot = localRoot.children[segment]
  }

  const insertAt = getAtPath(folderPath, rootPaths)
  if (layout) {
    if (!layout.export) throw new Error(`No export symbol found for ${layout.importPath}`)
    insertAt.layout = layout
  }
  if (page) {
    if (!page.export) throw new Error(`No export symbol found for ${page.importPath}`)
    insertAt.page = page
  }
}

const resolvePaths = async (root: string, paths: Path) => {
  const { files, directories } = await listFolderContent(root)
  for (const file of files) {
    const importPath = `${root.replace(rootDir, "")}/${file}`.replace("/src", "@dewey")

    const exportSymbol = await resolveExport(`${root}/${file}`)

    if (file === "layout.tsx") {
      insertPath(
        root,
        {
          export: exportSymbol,
          importPath,
          lazy: false,
        },
        null,
        paths
      )
    } else if (file === "page.tsx") {
      insertPath(
        root,
        null,
        {
          export: exportSymbol,
          lazy: false,
          importPath,
        },
        paths
      )
    } else if (file === "page.lazy.tsx") {
      insertPath(
        root,
        null,
        {
          export: exportSymbol,
          lazy: true,
          importPath,
        },
        paths
      )
    } else {
      throw new Error(`Unexpected file: ${file}`)
    }
  }

  for (const directory of directories) {
    await resolvePaths(`${root}/${directory}`, paths)
  }
}

type Param = { name: string; type: ParamType; optional: boolean }

const segmentsOf = (path: Path | null): Segment[] => {
  const segments: Segment[] = []
  for (let node = path; node; node = node.parent) {
    if (!node.ignored) segments.unshift(node)
  }
  return segments
}

const paramsOf = (path: Path | null): Param[] =>
  segmentsOf(path).flatMap(({ segmentType, variableName, optional }) =>
    segmentType === "literal" ? [] : [{ name: variableName, type: segmentType, optional }]
  )

const resolveParamTypes = (path: Path | null) => {
  const params = paramsOf(path)
  if (params.length === 0) return `Record<string, never>`
  return `{ ${params.map(({ name, type, optional }) => `${name}${optional ? "?" : ""}: ${PARAM_TYPES[type].type}`).join(", ")} }`
}

const routeKey = (path: Path) =>
  "/" +
  segmentsOf(path)
    .map(({ segmentType, variableName, optional }) =>
      segmentType === "literal" ? variableName : `:${variableName}${optional ? "?" : ""}`
    )
    .join("/")

const hrefBuilder = (path: Path) => {
  const url = segmentsOf(path)
    .map(({ segmentType, variableName, optional }) => {
      if (segmentType === "literal") return `/${variableName}`
      const value = PARAM_TYPES[segmentType].write(`params.${variableName}`)
      return optional ? `\${params.${variableName} === undefined ? "" : "/" + ${value}}` : `/\${${value}}`
    })
    .join("")
  const params = paramsOf(path)
  const argument =
    params.length === 0
      ? ""
      : `params: ${resolveParamTypes(path)}${params.every(param => param.optional) ? " = {}" : ""}`
  return `(${argument}) => \`${url || "/"}\``
}

const segmentToPath = (segment: string): Segment | IgnoredSegment => {
  let segmentName: string
  let segmentType: SegmentType

  let optional = false
  if (segment.startsWith("[") || segment.endsWith("]") || (segment.startsWith("{") && segment.endsWith("}"))) {
    optional = segment.startsWith("{") && segment.endsWith("}")
    const cleanSegment = segment.replace("[", "").replace("]", "").replace("{", "").replace("}", "")
    const segmentPlusType = cleanSegment.split(" ")
    if (segmentPlusType.length > 2) {
      throw new Error(
        `Invalid segment name "${cleanSegment}" in path "${segment}". Segment names cannot contain more than 1 space`
      )
    }

    if (segmentPlusType.length == 1) {
      segmentName = cleanSegment
      segmentType = "string"
    } else {
      segmentType = segmentPlusType[0] as SegmentType
      segmentName = segmentPlusType[1]
    }
  } else if (segment.startsWith("(") && segment.endsWith(")")) {
    return { ignored: true }
  } else {
    segmentName = segment
    segmentType = "literal"
  }
  if (!segmentName.match(/^[a-z]|[A-Z]$/)) {
    throw new Error(`Invalid segment name "${segmentName}" in path "${segment}". Segment names must be alphanumeric.`)
  }

  if (segmentType !== "literal" && !(segmentType in PARAM_TYPES)) {
    throw new Error(`Unknown segment type "${String(segmentType)}" in path "${segment}"`)
  }
  const segmentRegex = segmentType === "literal" ? segmentName : `(?<${segmentName}>${PARAM_TYPES[segmentType].regex})`

  return {
    ignored: false,
    segmentRegex,
    segmentType: segmentType,
    variableName: segmentName,
    optional,
  }
}

const loaderName = (page: Page) => `load${page.export}`

const getComponent = (page: Page, path: Path) => {
  const decoded = paramsOf(path).flatMap(({ name, type, optional }) => {
    const read = PARAM_TYPES[type].read(`params.${name}`)
    if (read === `params.${name}`) return []
    return [`${name}={${optional ? `params.${name} === undefined ? undefined : ${read}` : read}}`]
  })
  return `<${page.export} {...params} ${decoded.join(" ")}/>`
}

const buildRoutes = (paths: Path) => {
  const writeImports = (path: Path, imports: string[] = []): string[] => {
    const createImport = (p: Path["layout"] | Path["page"]) => {
      if (p?.lazy) {
        imports.push(
          `const ${loaderName(p)} = async () => ({'default': (await import('${p.importPath}')).${p.export}})`,
          `const ${p.export} = lazyView(${loaderName(p)})`
        )
      } else if (p) {
        imports.push(`import { ${p.export} } from '${p.importPath}'`)
      }
    }
    createImport(path.layout)
    createImport(path.page)
    for (const child in path.children) {
      imports.push(...writeImports(path.children[child]))
    }
    return imports
  }
  const imports = writeImports(paths, [
    'import { Route, Router, Switch } from "wouter"',
    'import { lazyView, preloadView, type Loader } from "@dewey/components/lazy-view.tsx"',
    'import { NotFound } from "@dewey/components/status-page.tsx"',
    'import { UUID } from "@dewey/client"',
  ])

  const cleanupPath = (path: string) => {
    return path.replaceAll("//", "/").replaceAll("/", "\\/")
  }

  const joinUrlPaths = (base: string, path: Path) => {
    if (path.ignored) {
      return base
    }
    if (path.optional) {
      return `${base}(?:/${path.segmentRegex})?`
    } else {
      return `${base}/${path.segmentRegex}`
    }
  }

  const pagesBelow = (path: Path, base = ""): string[] =>
    Object.values(path.children).flatMap(child => {
      const childPath = joinUrlPaths(base, child)
      return [...(child.page ? [childPath] : []), ...pagesBelow(child, childPath)]
    })

  // Captures the layout's own parameters only. wouter hands a route's parameters down to every route inside it, so one
  // that belongs to a page would render the layout and all its mounted pages again for each navigation.
  const layoutPattern = (baseUrl: string, path: Path) => {
    const isRoot = baseUrl === "/"
    const pages = [...(path.page ? [isRoot ? "/" : ""] : []), ...pagesBelow(path)]
    const alternatives = [...new Set(pages)].map(page => page.replaceAll(/\(\?<\w+>/g, "(?:"))
    return cleanupPath(`^${isRoot ? "" : baseUrl}(?:${alternatives.join("|")})$`)
  }

  const lazyRoutes: string[] = []
  const hrefRoutes: string[] = []

  const writeRoutes = (path: Path, baseUrl: string): string[] => {
    const content = []
    let parentsLayoutClose: string[] = []
    if (path.layout) {
      content.push(
        `<Route path={/${layoutPattern(baseUrl, path)}/}>`,
        `{(params: ${resolveParamTypes(path)})=> (`,
        `<${path.layout.export} {...params}>`
      )
      parentsLayoutClose = [`</${path.layout.export}>`, ")}", `</Route>`, ...parentsLayoutClose]
    }

    if (path.page) {
      hrefRoutes.push(`"${routeKey(path)}": ${hrefBuilder(path)}`)
      if (path.page.lazy) {
        lazyRoutes.push(`{ pattern: /^${cleanupPath(baseUrl)}$/, load: ${loaderName(path.page)} }`)
      }
      const contentStr = getComponent(path.page, path)
      const out = `
          <Route path={/^${cleanupPath(baseUrl)}$/}>
            { (params: ${resolveParamTypes(path)}) => {
              return (
                ${contentStr}
              )
            }}
          </Route>
      `
      content.push(out)
    }

    for (const [, child] of Object.entries(path.children)) {
      const childPath = joinUrlPaths(baseUrl, child)
      content.push(...writeRoutes(child, childPath))
    }

    return [...content, ...parentsLayoutClose]
  }

  const routes = writeRoutes(paths, "/")
  routes.push(`
  <Route>
    <NotFound/>
  </Route>
  `)

  const router = `
  export const Routes = () => {
    return (
      <Router>
        <Switch>
          ${routes.join("\n")}
        </Switch>
      </Router>
    )
  }
  `

  const prefetch = `
  const lazyRoutes: { pattern: RegExp; load: Loader<never> }[] = [
    ${lazyRoutes.join(",\n")}
  ]

  export const prefetchRoute = (path: string) => {
    for (const route of lazyRoutes) {
      if (route.pattern.test(path)) {
        preloadView(route.load)
        return
      }
    }
  }
  `

  const hrefs = `
  import type { UUID } from "@dewey/client/generated/models/uuid"

  const routes = {
    ${hrefRoutes.join(",\n")}
  }

  export type RoutePath = keyof typeof routes

  export const isUuid = (value: string): value is UUID => /^${PARAM_TYPES.uuid.regex}$/.test(value)

  export const href = <P extends RoutePath>(path: P, ...params: Parameters<(typeof routes)[P]>): string =>
    (routes[path] as (...args: typeof params) => string)(...params)
  `

  return { routes: imports.join("\n") + "\n" + prefetch + "\n" + router, hrefs }
}

const format = async (content: string, filepath: string) => {
  const prettier = await import("prettier")
  const config = await prettier.resolveConfig(filepath)
  return await prettier.format(content, { ...config!, filepath })
}

const writeIfChanged = async (file: string, content: string) => {
  const destinationFile = `${rootDir}/${file}`
  const currentContent = await nodeFs.promises.readFile(destinationFile, "utf-8").catch(() => "")
  if (currentContent.trim() !== content.trim()) {
    await nodeFs.promises.writeFile(destinationFile, content)
  }
}

const writeRoutesFile = async (makePretty: boolean) => {
  const paths: Path = {
    layout: null,
    page: null,
    children: {},
    parent: null,
    ignored: true,
  }
  await resolvePaths(routesDir, paths)
  const { routes, hrefs } = buildRoutes(paths)
  await writeIfChanged("src/routes.tsx", makePretty ? await format(routes, "src/000.tsx") : routes)
  await writeIfChanged("src/hrefs.ts", makePretty ? await format(hrefs, "src/000.ts") : hrefs)
}

if (process.argv && process.argv.includes("--write-routes")) {
  void writeRoutesFile(true)
}

export const buildRoutesPlugin = (): Plugin => {
  return {
    name: "rebuild-routes",
    enforce: "pre",
    buildStart: async () => {
      await writeRoutesFile(true)
    },
    watchChange: async id => {
      if (id.replace(__dirname, "").startsWith("/src/app/")) {
        await writeRoutesFile(true)
      }
    },
  }
}
