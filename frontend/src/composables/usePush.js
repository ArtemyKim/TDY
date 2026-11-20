// 푸시 구독 컴포저블 — 권한 요청, 구독, 서버 등록/해제 (FR-07, NFR-05, API.md §10)
//   브라우저 : 웹 푸시 — VAPID 키로 pushManager.subscribe → POST /push/subscriptions
//   안드로이드 앱(Capacitor) : 앱 안의 WebView 는 웹 푸시를 못 받는다 → FCM 기기 토큰을 받아 POST /push/fcm-tokens
// 어느 쪽이든 돌려주는 값({ supported, permission, subscribed, … })은 같아서 화면은 구분하지 않는다.
import { ref } from 'vue'
import { Capacitor } from '@capacitor/core'
import { PushNotifications } from '@capacitor/push-notifications'
import * as pushApi from '@/api/push'

const native = Capacitor.isNativePlatform()
/** 앱 알림 채널 id — 서버 FcmSender.CHANNEL_ID 와 같아야 한다 (다르면 소리 없는 기본 채널로 뜬다) */
const CHANNEL_ID = 'tdy'
/** 서버에 등록한 이 기기의 FCM 토큰 (해제할 때 필요) */
const TOKEN_KEY = 'tdy.fcmToken'
const savedToken = () => { try { return localStorage.getItem(TOKEN_KEY) || '' } catch (e) { return '' } }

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

/** 앱: FCM 에 기기를 등록하고 토큰을 받는다 (결과는 이벤트로 온다) */
function fcmToken() {
  return new Promise((resolve, reject) => {
    const handles = []
    const done = (fn, v) => { handles.forEach((h) => h.then((x) => x.remove())); fn(v) }
    handles.push(PushNotifications.addListener('registration', (t) => done(resolve, t.value)))
    handles.push(PushNotifications.addListener('registrationError', (e) => done(reject, new Error(e?.error || 'FCM 등록에 실패했어요'))))
    PushNotifications.register().catch((e) => done(reject, e))
  })
}

export function usePush() {
  const supported = native ||
    (typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window)
  const permission = ref(!native && supported ? Notification.permission : 'denied')
  const subscribed = ref(false)
  const busy = ref(false)
  const error = ref('')

  async function getRegistration() {
    // main.js 에서 등록한 SW 가 준비될 때까지 대기
    return navigator.serviceWorker.ready
  }

  /** 현재 브라우저(앱)의 구독 상태 확인 */
  async function refresh() {
    if (!supported) return false
    try {
      if (native) {
        permission.value = (await PushNotifications.checkPermissions()).receive
        subscribed.value = permission.value === 'granted' && !!savedToken()
        return subscribed.value
      }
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

  /** 앱 구독: 알림 권한 → 알림 채널 → FCM 토큰 → 서버 POST */
  async function subscribeNative() {
    let perm = (await PushNotifications.checkPermissions()).receive
    if (perm !== 'granted') perm = (await PushNotifications.requestPermissions()).receive
    permission.value = perm
    if (perm !== 'granted') {
      error.value = '알림 권한이 허용되지 않았어요'
      return false
    }
    // importance 4(높음) = 소리 + 화면 위쪽에 잠깐 뜨는 알림. 채널은 한 번 만들면 사용자가 폰 설정에서 바꿀 수 있다
    await PushNotifications.createChannel({ id: CHANNEL_ID, name: '탈때야 알림', description: '출발 · 탑승 확인 · 이례상황 · 일정 알림', importance: 4, vibration: true })
    const token = await fcmToken()
    await pushApi.saveFcmToken(token)
    try { localStorage.setItem(TOKEN_KEY, token) } catch (e) { /* 저장 못 해도 수신은 된다 (해제만 서버에 못 알린다) */ }
    subscribed.value = true
    return true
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
      if (native) return await subscribeNative()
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

  /** 구독 해제: 서버 DELETE → 브라우저 unsubscribe (앱: 토큰 DELETE → FCM 등록 해제) */
  async function unsubscribe() {
    if (!supported) return
    busy.value = true
    error.value = ''
    try {
      if (native) {
        const token = savedToken()
        if (token) {
          try {
            await pushApi.deleteFcmToken(token)
          } catch (e) { /* 서버 실패해도 기기 등록은 해제 */ }
        }
        await PushNotifications.unregister()
        try { localStorage.removeItem(TOKEN_KEY) } catch (e) { /* ignore */ }
        subscribed.value = false
        return
      }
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

  /**
   * 로그인 직후: 알림 권한이 이미 있으면 이 브라우저(기기)를 그 계정의 수신처로 등록한다. 브라우저에서는 권한 창을 새로 띄우지 않는다.
   * 앱은 계정의 푸시 설정이 켜져 있으면(askInApp) 권한을 묻는다 — 앱은 묻지 않으면 알림을 받을 길이 없고,
   * 안드로이드는 사용자가 거절하면 같은 창을 다시 띄우지 않으므로 로그인할 때마다 귀찮게 하지 않는다
   */
  async function subscribeIfAllowed(askInApp = false) {
    if (!supported) return
    if (native && askInApp) return void (await subscribe())
    const granted = native ? (await PushNotifications.checkPermissions()).receive === 'granted' : Notification.permission === 'granted'
    if (granted) await subscribe()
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

  return { supported, permission, subscribed, busy, error, refresh, subscribe, unsubscribe, subscribeIfAllowed, sendTest }
}
