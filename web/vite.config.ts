import { readdir, readFile, stat, writeFile } from 'node:fs/promises'
import path from 'node:path'
import { gzipSync, constants as zlib } from 'node:zlib'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

import { mockApi } from './dev/mock-api'

const outDir = path.resolve(__dirname, '../app/src/main/assets/web')

/**
 * 构建结束后给文本资源预压一份 gzip。
 *
 * NanoHTTPD 不会现场压缩，而 JS 包压缩后只有原来的三成左右。
 * 后端在客户端支持 gzip 时直接回 `<文件>.gzip`（带 Content-Encoding: gzip），
 * 热点上信号一般的设备首屏会快不少。压完反而更大的小文件不生成，后端自然回落到原文件。
 *
 * 后缀刻意用 `.gzip` 而不是 `.gz`：Android Gradle 插件合并 assets 时会把 `foo.js.gz`
 * 当成 `foo.js` 的重复资源（gz 是它认得的压缩后缀），直接打包失败。
 */
function gzipAssets(): Plugin {
  const COMPRESSIBLE = /\.(js|css|html|svg)$/
  let root = ''

  async function walk(dir: string): Promise<string[]> {
    const entries = await readdir(dir, { withFileTypes: true })
    const files = await Promise.all(
      entries.map((entry) => {
        const full = path.join(dir, entry.name)
        return entry.isDirectory() ? walk(full) : Promise.resolve([full])
      }),
    )
    return files.flat()
  }

  return {
    name: 'hotspotgate-gzip-assets',
    apply: 'build',
    configResolved(config) {
      root = path.resolve(config.root, config.build.outDir)
    },
    async closeBundle() {
      const files = (await walk(root)).filter((file) => COMPRESSIBLE.test(file))
      const lines: string[] = []
      for (const file of files) {
        const source = await readFile(file)
        const compressed = gzipSync(source, { level: zlib.Z_BEST_COMPRESSION })
        if (compressed.length >= source.length) continue
        await writeFile(`${file}.gzip`, compressed)
        const { size } = await stat(file)
        lines.push(
          `  ${path.relative(root, file).padEnd(36)} ${(size / 1024).toFixed(1).padStart(7)} kB → ${(compressed.length / 1024).toFixed(1).padStart(6)} kB gzip`,
        )
      }
      if (lines.length) console.log(`\n预压缩 .gzip（供后端按 Accept-Encoding 直接返回）：\n${lines.join('\n')}\n`)
    },
  }
}

/**
 * 本地开发：
 * - 不设 HOTSPOT_DEV_TARGET：走内置 mock（dev/mock-api.ts），场景用 ?mock=off|auth|alerts|flaky 切换；
 * - 设了：把 /api 代理到真机，例如 HOTSPOT_DEV_TARGET=http://10.222.39.193:8080 npm run dev。
 */
const devTarget = process.env.HOTSPOT_DEV_TARGET

export default defineConfig({
  plugins: [react(), tailwindcss(), gzipAssets(), ...(devTarget ? [] : [mockApi()])],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  build: {
    // 直接输出到 APK 的 assets 里，NanoHTTPD 从 assets/web/ 提供静态文件
    outDir,
    emptyOutDir: true,
    // 连上热点的设备可能没有外网，所有资源必须本地打包，不留 CDN 引用
    assetsInlineLimit: 4096,
    target: 'es2020',
    sourcemap: false,
    // 现代浏览器都支持 modulepreload，省掉 polyfill
    modulePreload: { polyfill: false },
    rollupOptions: {
      output: {
        // React 相关单独一个包：业务代码改了，这部分缓存还能接着用
        manualChunks(id) {
          if (/node_modules\/(react|react-dom|scheduler)\//.test(id)) return 'react'
          if (id.includes('node_modules/@radix-ui') || id.includes('node_modules/@floating-ui')) return 'radix'
        },
      },
    },
  },
  server: {
    port: 5273,
    proxy: devTarget
      ? {
          '/api': {
            target: devTarget,
            changeOrigin: true,
          },
        }
      : undefined,
  },
})
