import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// En desarrollo, Vite (http://localhost:5173) reenvía /api al backend HTTPS local.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: { "/api": { target: "https://localhost:8443", changeOrigin: false, secure: false } },
  },
  build: { outDir: "dist", sourcemap: false, target: "es2020" },
});
