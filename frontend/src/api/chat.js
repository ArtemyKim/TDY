// 익명 메신저 REST API — 과거 메시지, 글 있는 정류장, STOMP 브로커 주소 (API.md §12). 실시간은 composables/useStomp.js
import http, { API_BASE } from './http'

/** stopId 로 조회하거나 all=true 로 전체 (최근 24시간, 최대 100) */
export const listMessages = (stopId) =>
  http.get('/chat/messages', { params: stopId ? { stopId } : { all: true } }).then((r) => r.data)
/** 정류장 여러 곳을 묶어서 조회 — 내 주변 100m 안의 정류장들("전체" 탭) */
export const listMessagesOf = (stopIds) =>
  http.get('/chat/messages', { params: { stopIds: (stopIds || []).join(',') } }).then((r) => r.data)
export const activeStops = () => http.get('/chat/stops/active').then((r) => r.data) // [{ stopId, name, count }]

/** API base(http://host/api) 에서 STOMP WebSocket 주소(ws://host/ws) 를 만든다 */
export const brokerUrl = () => {
  try {
    const u = new URL(API_BASE, window.location.origin)
    u.protocol = u.protocol === 'https:' ? 'wss:' : 'ws:'
    u.pathname = '/ws'
    u.search = ''
    return u.toString()
  } catch (e) {
    return 'ws://localhost:8080/ws'
  }
}
