import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';
import { loadGuiTestsConfig } from '../sportmeet-guiTests/guiTests-env.js';

const { apiPort, webPort } = loadGuiTestsConfig();

// Separate development proxy for GUI tests ONLY. Default vite.config.js is unchanged.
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
