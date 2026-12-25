// A texture worker: makes the texture it is asked for and sends back the
// arrays (their buffers moved, not copied). See pregenerate in texgen.js.
import { GEN, SIZES } from './texraw.js'

self.onmessage = (e) => {
  const { name } = e.data
  const raw = GEN[name](SIZES[name] || 512)
  self.postMessage({ name, raw }, [raw.albedo.buffer, raw.normal.buffer, ...(raw.rmap ? [raw.rmap.buffer] : [])])
}
