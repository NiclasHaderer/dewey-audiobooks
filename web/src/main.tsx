import { openStorage } from "@dewey/client/app-storage"
import { runtime } from "@dewey/runtime"

// The stores read what the runtime keeps, so the app renders once they have it.
void runtime.start().then(() => {
  openStorage(runtime.storage)
  return import("./start")
})
