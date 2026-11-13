// 노선 API — 노선 검색/상세/실시간 버스/형상/이례상황/후보, SSE 주소 (API.md §4, FR-03, FR-04)
import http, { API_BASE } from './http'

export const findRoutes = (number) => http.get('/routes', { params: { number } }).then((r) => r.data)
export const getRoute = (routeId) => http.get(`/routes/${routeId}`).then((r) => r.data) // Route + { stops, runningBuses }
export const getBuses = (routeId) => http.get(`/routes/${routeId}/buses`).then((r) => r.data) // { buses, updatedAt, stale }
export const getPath = (routeId, fromStopId, toStopId) =>
  http.get(`/routes/${routeId}/path`, { params: { fromStopId, toStopId } }).then((r) => r.data) // { points, fromStop?, toStop? } 구간 지정 시 그 구간만
export const getRouteIncidents = (routeId) => http.get(`/routes/${routeId}/incidents`).then((r) => r.data)
/** 경로 구간에 노선 추가 후보: 승차→하차 정류장을 순서대로 지나는 노선 (LegRoute[], 순번 포함) */
export const getLegCandidates = (fromStopId, toStopId) => http.get('/routes/candidates/legs', { params: { fromStopId, toStopId } }).then((r) => r.data)
export const getCandidates = (fromStopId, toStopId) => http.get('/routes/candidates', { params: { fromStopId, toStopId } }).then((r) => r.data)
/** SSE 주소 (event "buses", 30초) — useSse 에 넘긴다 */
export const busStreamUrl = (routeId) => `${API_BASE}/stream/routes/${routeId}`
