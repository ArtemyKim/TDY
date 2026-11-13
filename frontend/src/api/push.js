// 푸시 구독 API 🔒 — VAPID 키/구독 등록·해제/테스트 발송 (API.md §10, FR-07, NFR-05)
import http from './http'

export const getVapidPublicKey = () => http.get('/push/vapid-public-key').then((r) => r.data.publicKey)
export const saveSubscription = (subscriptionJson) => http.post('/push/subscriptions', subscriptionJson)
export const deleteSubscription = (endpoint) => http.delete('/push/subscriptions', { data: { endpoint } })
export const sendTestPush = () => http.post('/push/test')
