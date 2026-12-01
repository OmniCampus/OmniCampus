import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

// The page tests run in a browser-like DOM; the vite.config.ts build settings do not apply to them.
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
  },
})
