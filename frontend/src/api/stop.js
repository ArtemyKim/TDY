// 정류장 API — 주변 정류장, 정류장 상세, 도착 정보 (API.md §3, FR-01, FR-04)
import http from './http'

/** withDirection=true 면 정류장마다 방면(다음 정류장 이름)을 함께 받는다 — 같은 이름 정류장 구분용 (익명 메신저) */
export const nearbyStops = (lat, lng, radius = 500, withDirection = false) =>
  http.get('/stops', { params: { lat, lng, radius, ...(withDirection ? { withDirection: true } : {}) } }).then((r) => r.data)
// Stop + { routes, subway }. withDirection=true 면 방면도 함께 (메신저가 100m 밖 정류장의 방향을 알려 줄 때)
export const getStop = (stopId, withDirection = false) =>
  http.get(`/stops/${stopId}`, { params: withDirection ? { withDirection: true } : {} }).then((r) => r.data)
export const getArrivals = (stopId, type = 'ALL') => http.get(`/stops/${stopId}/arrivals`, { params: { type } }).then((r) => r.data)
