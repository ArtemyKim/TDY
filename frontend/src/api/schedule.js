// 스케줄러 일정 API 🔒 — 계정별 서버 저장 (API.md §11-1). 예전에는 브라우저 localStorage 에만 두었다
import http from './http'

export const listSchedules = () => http.get('/schedules').then((r) => r.data)
export const createSchedule = (body) => http.post('/schedules', body).then((r) => r.data)
export const updateSchedule = (id, body) => http.put(`/schedules/${id}`, body).then((r) => r.data)
export const deleteSchedule = (id) => http.delete(`/schedules/${id}`).then(() => true)
