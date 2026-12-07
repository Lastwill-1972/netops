import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 代理时剥掉浏览器的 Origin 头：后端 WebConfig 只放行 5173 两个来源，
// 一旦 dev server 漂到 5174 或从局域网 IP 打开，POST 的 Origin 不在白名单就会被判 403 Invalid CORS request。
const apiProxy = {
  target: 'http://127.0.0.1:8080',
  changeOrigin: true,
  configure: (proxy) => proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('origin')),
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  // 后端 http://127.0.0.1:8080；dev 与 preview 都走代理，浏览器侧永远是同源，不触发后端 CORS 白名单
  server: {
    port: 5173,
    strictPort: true, // 端口被占就直接报错，不要偷偷换到 5174（换了来源就变，后端 CORS 会 403）
    proxy: { '/api': apiProxy },
  },
  preview: {
    port: 4173,
    strictPort: true,
    proxy: { '/api': apiProxy },
  },
})
