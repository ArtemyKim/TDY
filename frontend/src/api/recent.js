// 최근 검색 API — 🔒 서버 저장 (비회원은 stores/search.js 가 localStorage 사용) (API.md §2, FR-10)
import http from './http'

export const listRecent = () => http.get('/recent-searches').then((r) => r.data)
export const addRecent = (body) => http.post('/recent-searches', body) // { targetType, targetId?, name, sub?, lat?, lng? }
export const deleteRecent = (id) => http.delete(`/recent-searches/${id}`)
export const clearRecent = () => http.delete('/recent-searches')
