// 정류장 API — 주변 정류장, 정류장 상세, 도착 정보 (API.md §3, FR-01, FR-04)
import http from './http'

export const nearbyStops = (lat, lng, radius = 500) => http.get('/stops', { params: { lat, lng, radius } }).then((r) => r.data)
export const getStop = (stopId) => http.get(`/stops/${stopId}`).then((r) => r.data) // Stop + { routes, subway }
export const getArrivals = (stopId, type = 'ALL') => http.get(`/stops/${stopId}/arrivals`, { params: { type } }).then((r) => r.data)
