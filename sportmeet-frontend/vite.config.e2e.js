import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';
import { loadE2eConfig } from '../gui-tests/e2e-env.js';

const { apiPort, webPort } = loadE2eConfig();

// Separate development proxy for E2E ONLY. Default vite.config.js is unchanged.
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: Number(webPort),
    strictPort: true,
    proxy: {
      '/api': { target: `http://127.0.0.1:${apiPort}`, changeOrigin: true },
    },
  },
});
