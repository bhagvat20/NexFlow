import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const proxyConfig = {
  '/api': {
    target: 'http://localhost:8080',
    changeOrigin: true,
  },
  '/h2-console': {
    target: 'http://localhost:8080',
    changeOrigin: true,
  },
  '/actuator': {
    target: 'http://localhost:8080',
    changeOrigin: true,
  },
};

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    allowedHosts: true,
    proxy: proxyConfig,
  },
  preview: {
    port: 5173,
    strictPort: true,
    allowedHosts: true,
    proxy: proxyConfig,
  },
});
