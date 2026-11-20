// 앱 진입점 — Vue 앱 생성, Pinia/Router 등록, 서비스워커 등록, 로그인 상태·공개 설정 복원 (FR-08, NFR-05)
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { registerSW } from 'virtual:pwa-register'
import { PushNotifications } from '@capacitor/push-notifications'
import App from './App.vue'
import router from './router'
import './styles/base.css'
import './styles/desktop.css'
import { useAuthStore } from './stores/auth'
import { useUiStore } from './stores/ui'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

// 저장된 토큰이 있으면 /auth/me 로 사용자 정보를 먼저 복원한다.
// 라우터는 app.use(router) 시점에 첫 내비게이션을 시작하므로, 그 전에 복원이 끝나야
// /routines 같은 딥링크가 로그인 화면으로 튕기지 않는다.
const auth = useAuthStore(pinia)
const ui = useUiStore(pinia)
ui.loadPublicConfig() // TMAP 키·메신저 반경 등 (실패해도 앱은 동작)
// PWA 서비스워커 등록 (vite-plugin-pwa 가 dev/prod 경로를 알아서 처리)
// Capacitor 앱(안드로이드 WebView) 안에서는 푸시·캐시를 네이티브가 담당하므로 등록하지 않는다
const isNativeApp = !!window.Capacitor?.isNativePlatform?.()
auth.restore().finally(() => {
  app.use(router)
  app.mount('#app')
  // 앱: 푸시 알림을 누르면 payload 의 url 화면으로 간다 (브라우저에서는 sw.js 의 notificationclick 이 한다).
  // 알림을 눌러 앱이 켜진 경우에도 리스너를 붙인 뒤에 이벤트가 온다
  if (isNativeApp) {
    PushNotifications.addListener('pushNotificationActionPerformed', (a) => {
      const url = a.notification?.data?.url
      if (url) router.isReady().then(() => router.push(url))
    })
  }
})

if (!isNativeApp) {
  registerSW({
    immediate: true,
    onRegisterError(e) {
      console.warn('[TDY] 서비스워커 등록 실패', e)
    },
  })
} else {
  console.info('[TDY] Capacitor 앱 모드 — 서비스워커 생략')
}
