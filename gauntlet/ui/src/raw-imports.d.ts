// Vite `?raw` imports: the file's text as a string (mock mode loads the real ladder tests this way, on demand).
declare module '*?raw' {
  const text: string;
  export default text;
}

// Build-time flags Vite fills in (VITE_DEMO: the hosted demo build).
interface ImportMeta {
  readonly env: Record<string, string | undefined>;
}
