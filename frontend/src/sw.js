// 서비스워커 — Workbox 프리캐시 + 푸시 알림 수신 + 알림 클릭 시 /notification/{routineId} 이동 (FR-07, NFR-05)
// vite-plugin-pwa(injectManifest)가 self.__WB_MANIFEST 자리에 빌드 파일 목록을 채워 넣는다.
import { precacheAndRoute, cleanupOutdatedCaches, createHandlerBoundToURL } from 'workbox-precaching'
import { registerRoute, NavigationRoute } from 'workbox-routing'
import { NetworkFirst } from 'workbox-strategies'

self.skipWaiting()
self.addEventListener('activate', () => self.clients.claim())

cleanupOutdatedCaches()
precacheAndRoute(self.__WB_MANIFEST || [])

// SPA 라우팅: 페이지 이동 요청은 모두 index.html 로 (API·sw·ws 요청은 제외)
try {
  registerRoute(
    new NavigationRoute(createHandlerBoundToURL('index.html'), {
      denylist: [/^\/api\//, /\/sw\.js$/, /\/ws/],
    }),
  )
} catch (e) {
  // dev 모드에서는 index.html 이 프리캐시에 없을 수 있어 무시
}

// API 응답은 네트워크 우선, 실패 시 캐시 (NFR-02: 오프라인에서도 마지막 값 표시). SSE 스트림은 제외
registerRoute(
  ({ url }) => url.pathname.startsWith('/api/') && !url.pathname.startsWith('/api/stream'),
  new NetworkFirst({ cacheName: 'tdy-api', networkTimeoutSeconds: 5 }),
)

// ---------- 푸시 수신 (API.md §10) ----------
// payload: { type:"DEPART"|"BOARDING_CHECK"|"INCIDENT"|"SCHEDULE_PRE"|"SCHEDULE_DEPART"|"TEST", title, body, routineId, url }
//          루틴 알림 url = "/notification/{routineId}", 일정 알림 url = "/schedules/{id}/map" (경로 없으면 "/schedules")
self.addEventListener('push', (event) => {
  let data = {}
  try {
    data = event.data ? event.data.json() : {}
  } catch (e) {
    data = { title: '탈때야', body: event.data ? event.data.text() : '' }
  }
  const title = data.title || '탈때야'
  const url = data.url || (data.routineId ? `/notification/${data.routineId}` : '/')
  const options = {
    body: data.body || '',
    icon: '/icons/icon-192.png',
    badge: '/icons/icon-192.png',
    // 루틴 알림은 루틴마다, 일정 알림(routineId 없음)은 가는 주소마다 하나씩 — 같은 tag 는 브라우저가 하나로 합친다
    tag: data.type ? `tdy-${data.type}-${data.routineId || (String(data.type).startsWith('SCHEDULE_') ? url : '')}` : 'tdy',
    renotify: true,
    data: { url, type: data.type, routineId: data.routineId },
    // 탑승 확인 푸시는 바로 답할 수 있게 액션 버튼 제공 (Android Chrome)
    actions: data.type === 'BOARDING_CHECK' ? [{ action: 'open', title: '확인하기' }] : [],
  }
  event.waitUntil(self.registration.showNotification(title, options))
})

// ---------- 알림 클릭: 해당 루틴 알림 화면(/notification/:routineId)으로 이동 ----------
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const targetUrl = (event.notification.data && event.notification.data.url) || '/'
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
      // 이미 열린 창이 있으면 그 창을 포커스하고 이동
      for (const client of clients) {
        if ('focus' in client) {
          client.focus()
          if ('navigate' in client) return client.navigate(targetUrl)
          return
        }
      }
      return self.clients.openWindow(targetUrl)
    }),
  )
})
