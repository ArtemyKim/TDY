// 이례상황 API — 주변 목록, 상세(영향 노선) (API.md §8, FR-11)
import http from './http'

export const listIncidents = (params) => http.get('/incidents', { params }).then((r) => r.data) // { date?, lat?, lng?, radius? }
export const getIncident = (id) => http.get(`/incidents/${id}`).then((r) => r.data) // Incident + { impacts }
