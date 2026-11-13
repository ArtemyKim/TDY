// 상태·설정 API — /health, /config/public (API.md §0). TMAP 앱키·메신저 반경을 여기서 받는다 (NFR-03)
import http from './http'

export const getHealth = () => http.get('/health').then((r) => r.data)
export const getPublicConfig = () => http.get('/config/public').then((r) => r.data)
