// Vite 설정 — Vue 플러그인 + PWA(injectManifest: src/sw.js를 직접 작성한 서비스워커로 사용) (NFR-05)
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { VitePWA } from 'vite-plugin-pwa'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [
    vue(),
    VitePWA({
      strategies: 'injectManifest', // 직접 만든 src/sw.js 를 사용 (푸시·알림 클릭 처리 포함)
      srcDir: 'src',
      filename: 'sw.js',
      registerType: 'autoUpdate',
      manifest: false, // public/manifest.webmanifest 를 그대로 사용
      injectManifest: {
        globPatterns: ['**/*.{js,css,html,png,svg,webmanifest}'],
      },
      devOptions: {
        enabled: true, // 개발 서버에서도 SW 등록 (푸시 테스트용)
        type: 'module',
      },
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    // 외부 시연(Cloudflare Tunnel): 터널은 5173 하나만 열고 /api·/ws 는 여기서 백엔드로 넘긴다 (.env.example 참고).
    // 백엔드 CORS 허용 목록(tdy.cors.allowed-origins)을 그대로 통과하도록 Origin 을 개발 서버 주소로 바꿔 보낸다.
    allowedHosts: ['.trycloudflare.com'],
    proxy: {
      '/api': { target: 'http://localhost:8080', headers: { origin: 'http://localhost:5173' } },
      '/ws': { target: 'http://localhost:8080', ws: true, headers: { origin: 'http://localhost:5173' } },
    },
  },
})
