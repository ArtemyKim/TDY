// 대중교통 경로 API — TMAP 경로탐색 (API.md §7, FR-02, EI-08)
import http from './http'

/** { start:{lat,lng,name}, end:{lat,lng,name}, departAt? } → { itineraries, incidents, source } */
export const findTransitRoutes = (body) => http.post('/transit/routes', body).then((r) => r.data)
