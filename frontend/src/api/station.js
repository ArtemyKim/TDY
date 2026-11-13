// 지하철역 API — 검색/주변, 역 상세, 도착 정보 (API.md §6, FR-02)
import http from './http'

export const searchStations = (q) => http.get('/stations', { params: { q } }).then((r) => r.data)
export const nearbyStations = (lat, lng, radius = 1000) => http.get('/stations', { params: { lat, lng, radius } }).then((r) => r.data)
export const getStation = (stationId) => http.get(`/stations/${stationId}`).then((r) => r.data) // Station + { nearbyStops }
export const getStationArrivals = (stationId) => http.get(`/stations/${stationId}/arrivals`).then((r) => r.data)
