// 푸시 구독 API 🔒 — VAPID 키/구독 등록·해제/테스트 발송 (API.md §10, FR-07, NFR-05)
import http from './http'

export const getVapidPublicKey = () => http.get('/push/vapid-public-key').then((r) => r.data.publicKey)
export const saveSubscription = (subscriptionJson) => http.post('/push/subscriptions', subscriptionJson)
export const deleteSubscription = (endpoint) => http.delete('/push/subscriptions', { data: { endpoint } })
export const sendTestPush = () => http.post('/push/test')
// 안드로이드 앱(Capacitor): FCM 기기 토큰 등록·해제 — 앱 안에서는 웹 푸시 구독 대신 이것을 쓴다
export const saveFcmToken = (token) => http.post('/push/fcm-tokens', { token })
export const deleteFcmToken = (token) => http.delete('/push/fcm-tokens', { data: { token } })
