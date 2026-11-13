// 검색 API — 통합 검색, 역지오코딩 (API.md §2, FR-02)
import http from './http'

/** q + 현재 위치(거리순) → { routes, stops, stations, places } */
export const search = (q, lat, lng) => http.get('/search', { params: { q, lat, lng } }).then((r) => r.data)
/** 지도에서 직접 찍기 → { address, nearestStop } */
export const reverseGeocode = (lat, lng) => http.get('/geocode/reverse', { params: { lat, lng } }).then((r) => r.data)
