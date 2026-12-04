/// <reference types="vite/client" />
// Vite's client types: import.meta.glob (the help library, src/help/manual.ts),
// import.meta.env, and `?raw` imports.

/** This build's id (vite.config.ts), compared with /version.json to spot a newer deploy. */
declare const __BUILD_ID__: string

// The US states and counties map (us-atlas, public domain Census boundaries),
// already projected to 975×610 with Alaska and Hawaii inset (2026-12-04).
declare module 'us-atlas/counties-albers-10m.json' {
  import type { Topology } from 'topojson-specification'
  const topology: Topology
  export default topology
}
