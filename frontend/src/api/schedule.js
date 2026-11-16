// 스케줄러 일정 API 🔒 — 계정별 저장 (API.md §9-1)
import http from './http'

export const listSchedules = () => http.get('/schedules').then((r) => r.data) // Schedule[]
export const createSchedule = (body) => http.post('/schedules', body).then((r) => r.data)
export const updateSchedule = (id, body) => http.put(`/schedules/${id}`, body).then((r) => r.data)
export const deleteSchedule = (id) => http.delete(`/schedules/${id}`)
