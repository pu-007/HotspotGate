import path from 'node:path'
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  build: {
    // 直接输出到 APK 的 assets 里，NanoHTTPD 从 assets/web/ 提供静态文件
    outDir: path.resolve(__dirname, '../app/src/main/assets/web'),
    emptyOutDir: true,
    // 连上热点的设备可能没有外网，所有资源必须本地打包，不留 CDN 引用
    assetsInlineLimit: 4096,
    target: 'es2020',
    sourcemap: false,
  },
  server: {
    port: 5273,
    proxy: {
      // 本地开发时把 API 打到真机上，方便调样式（改成你的网关 IP）
      '/api': {
        target: process.env.HOTSPOT_DEV_TARGET ?? 'http://192.168.43.1:8080',
        changeOrigin: true,
      },
    },
  },
})
