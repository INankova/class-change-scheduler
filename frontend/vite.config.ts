import { defineConfig } from "vite";

const api = "http://localhost:8080";

export default defineConfig({
  server: {
    port: 5173,
    proxy: {
      "/api": { target: api, changeOrigin: false },
      "/v3": { target: api, changeOrigin: false },
    },
  },
  build: {
    outDir: "../target/classes/static",
    emptyOutDir: true,
    sourcemap: true,
  },
});
