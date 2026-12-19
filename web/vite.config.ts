import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import basicSsl from "@vitejs/plugin-basic-ssl";

// `pnpm dev:lan`：手機相機需要 HTTPS，用自簽憑證開到區網
export default defineConfig(({ mode }) => ({
  plugins: [react(), ...(mode === "lan" ? [basicSsl()] : [])],
  server: {
    proxy: { "/api": "http://localhost:8080", "/covers": "http://localhost:8081" },
  },
}));
