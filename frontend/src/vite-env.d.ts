/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Endereço do back-end (opcional). Vazio: usa o proxy do Vite. Ver services/api.ts. */
  readonly VITE_API_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
