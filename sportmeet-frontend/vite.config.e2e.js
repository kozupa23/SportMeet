import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// Separate development proxy for E2E ONLY. Default vite.config.js is unchanged.
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5174,
    strictPort: true,
    proxy: {
      '/api': { target: 'http://127.0.0.1:18080', changeOrigin: true },
    },
  },
});
