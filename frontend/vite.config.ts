import tailwindcss from '@tailwindcss/vite'
import { tanstackRouter } from '@tanstack/router-plugin/vite'
import react from '@vitejs/plugin-react'
import path from 'node:path'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [tanstackRouter({ target: 'react', autoCodeSplitting: !process.env.VITEST }), react(), tailwindcss()],
  resolve: { alias: { '@': path.resolve(import.meta.dirname, './src') } },
  // Dev: Vite on 5174, the backend on 8081.
  server: { port: 5174, strictPort: true, proxy: { '/api': 'http://localhost:8081' } },
  // The jar serves the build from classpath:/static.
  build: { outDir: '../target/classes/static', emptyOutDir: true },
  test: { environment: 'jsdom', setupFiles: ['./src/test-setup.ts'], globals: true },
})
