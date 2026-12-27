import { defineConfig } from 'vite';

export default defineConfig({
  // Supports root deployment (/s/:id) and subpath GitHub Pages via VITE_BASE=/parkping/
  base: process.env.VITE_BASE || '/',
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_API_PROXY || 'http://127.0.0.1:8787',
        changeOrigin: true,
      },
    },
  },
  build: {
    target: 'es2020',
    outDir: 'dist',
    assetsInlineLimit: 4096,
    cssMinify: true,
    minify: 'esbuild',
    sourcemap: false,
    reportCompressedSize: true,
  },
});
