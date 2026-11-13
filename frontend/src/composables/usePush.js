// 웹 푸시 구독 컴포저블 — 권한 요청, VAPID 키로 pushManager.subscribe, 서버 등록/해제 (FR-07, NFR-05, API.md §10)
import { ref } from 'vue'
import * as pushApi from '@/api/push'

/** base64url 문자열 → Uint8Array (applicationServerKey 용) */
function urlBase64ToUint8Array(base64String) {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4)
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/')
  const raw = atob(base64)
  return Uint8Array.from([...raw].map((c) => c.charCodeAt(0)))
}

/**
 * 브라우저에 남아 있는 구독이 지금 서버 VAPID 공개키로 만들어진 것인지 확인.
 * 키를 다시 만들면 예전 구독으로는 푸시가 거절되므로(403) 새로 구독해야 한다.
 * 브라우저가 구독 키를 알려주지 않으면 판단할 수 없으니 그대로 쓴다.
 */
function isSameKey(sub, publicKey) {
  const used = sub?.options?.applicationServerKey
  if (!used) return true
  const a = new Uint8Array(used)
  const b = urlBase64ToUint8Array(publicKey)
  return a.length === b.length && a.every((v, i) => v === b[i])
}

export function usePush() {
  const supported =
    typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window
  const permission = ref(supported ? Notification.permission : 'denied')
  const subscribed = ref(false)
  const busy = ref(false)
  const error = ref('')

  async function getRegistration() {
    // main.js 에서 등록한 SW 가 준비될 때까지 대기
    return navigator.serviceWorker.ready
  }

  /** 현재 브라우저의 구독 상태 확인 */
  async function refresh() {
    if (!supported) return false
    try {
      const reg = await getRegistration()
      const sub = await reg.pushManager.getSubscription()
      subscribed.value = !!sub
      permission.value = Notification.permission
      return subscribed.value
    } catch (e) {
      subscribed.value = false
      return false
    }
  }

  /** 구독: 권한 요청 → VAPID 키 조회 → (키가 바뀐 예전 구독은 해제) → subscribe → 서버 POST */
  async function subscribe() {
    if (!supported) {
      error.value = '이 브라우저는 푸시 알림을 지원하지 않아요'
      return false
    }
    busy.value = true
    error.value = ''
    try {
      const perm = await Notification.requestPermission()
      permission.value = perm
      if (perm !== 'granted') {
        error.value = '알림 권한이 허용되지 않았어요'
        return false
      }
      const publicKey = await pushApi.getVapidPublicKey()
      if (!publicKey) {
        error.value = '서버에 푸시 키(VAPID)가 설정되지 않았어요'
        return false
      }
      const reg = await getRegistration()
      let sub = await reg.pushManager.getSubscription()
      // 서버 키가 바뀌었으면 예전 구독을 서버·브라우저에서 모두 지우고 새로 만든다
      if (sub && !isSameKey(sub, publicKey)) {
        try {
          await pushApi.deleteSubscription(sub.endpoint)
        } catch (e) { /* 서버에 없던 구독이어도 계속 진행 */ }
        await sub.unsubscribe()
        sub = null
      }
      if (!sub) {
        sub = await reg.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: urlBase64ToUint8Array(publicKey),
        })
      }
      await pushApi.saveSubscription(sub.toJSON())
      subscribed.value = true
      return true
    } catch (e) {
      error.value = e?.message || '푸시 구독에 실패했어요'
      return false
    } finally {
      busy.value = false
    }
  }

  /** 구독 해제: 서버 DELETE → 브라우저 unsubscribe */
  async function unsubscribe() {
    if (!supported) return
    busy.value = true
    error.value = ''
    try {
      const reg = await getRegistration()
      const sub = await reg.pushManager.getSubscription()
      if (sub) {
        try {
          await pushApi.deleteSubscription(sub.endpoint)
        } catch (e) { /* 서버 실패해도 브라우저 구독은 해제 */ }
        await sub.unsubscribe()
      }
      subscribed.value = false
    } catch (e) {
      error.value = e?.message || '구독 해제에 실패했어요'
    } finally {
      busy.value = false
    }
  }

  async function sendTest() {
    error.value = ''
    try {
      await pushApi.sendTestPush()
      return true
    } catch (e) {
      error.value = e?.message || '테스트 알림 전송 실패'
      return false
    }
  }

  return { supported, permission, subscribed, busy, error, refresh, subscribe, unsubscribe, sendTest }
}
