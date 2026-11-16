// 화장실 API — 지도 화면 범위의 정류장 근처 화장실 (API.md §3-1)
import http from './http'

export const nearbyToilets = (lat, lng, radius = 500) => http.get('/toilets', { params: { lat, lng, radius } }).then((r) => r.data)
