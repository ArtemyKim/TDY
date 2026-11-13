// 즐겨찾기 API 🔒 — 목록(3그룹), 추가, 삭제, 순서 (API.md §11, FR-09)
import http from './http'

export const listFavorites = () => http.get('/favorites').then((r) => r.data) // { stops, routes, places }
export const addFavorite = (body) => http.post('/favorites', body).then((r) => r.data) // { targetType, targetId?, name?, address?, lat?, lng? }
export const deleteFavorite = (id) => http.delete(`/favorites/${id}`)
export const reorderFavorites = (ids) => http.put('/favorites/order', { ids })
