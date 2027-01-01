export class FakeFile {
  readonly kind = "file"
  content = new Blob()
  open = false

  getFile = () => Promise.resolve(this.content)

  createWritable() {
    this.open = true
    const chunks: Uint8Array<ArrayBuffer>[] = []
    return Promise.resolve(
      new WritableStream<Uint8Array<ArrayBuffer>>({
        write: chunk => void chunks.push(chunk),
        close: () => {
          this.content = new Blob(chunks)
          this.open = false
        },
        abort: () => {
          this.open = false
        },
      })
    )
  }
}

const notFound = () => new DOMException("No such entry", "NotFoundError")

// The browser's private file system, for tests
export class FakeFolder {
  readonly kind = "directory"
  readonly children = new Map<string, FakeFolder | FakeFile>()

  private child = <T extends FakeFolder | FakeFile>(name: string, create: boolean | undefined, make: () => T) => {
    if (!this.children.has(name)) {
      if (!create) return Promise.reject(notFound())
      this.children.set(name, make())
    }
    return Promise.resolve(this.children.get(name) as T)
  }

  getDirectoryHandle = (name: string, options?: { create?: boolean }) =>
    this.child(name, options?.create, () => new FakeFolder())

  getFileHandle = (name: string, options?: { create?: boolean }) =>
    this.child(name, options?.create, () => new FakeFile())

  entries = () => this.children.entries()

  hasOpenFile = (): boolean =>
    [...this.children.values()].some(child => (child instanceof FakeFile ? child.open : child.hasOpenFile()))

  // Like a browser, which refuses to remove a folder with content unless asked to, or while a file in it is still being
  // written.
  removeEntry = (name: string, options?: { recursive?: boolean }) => {
    const child = this.children.get(name)
    if (!child) return Promise.reject(notFound())
    if (child instanceof FakeFolder && child.children.size > 0 && !options?.recursive) {
      return Promise.reject(new DOMException("The folder is not empty", "InvalidModificationError"))
    }
    if (child instanceof FakeFolder && child.hasOpenFile()) {
      return Promise.reject(new DOMException("A file is open", "NoModificationAllowedError"))
    }
    this.children.delete(name)
    return Promise.resolve()
  }
}
