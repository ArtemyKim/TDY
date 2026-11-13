// 루틴 API 🔒 — CRUD, 후보 경로, 미리보기, 오늘 상태, 대상 변경, 출발, 탑승 결과 (API.md §9, FR-06, FR-07)
import http from './http'

export const listRoutines = () => http.get('/routines').then((r) => r.data)
export const createRoutine = (body) => http.post('/routines', body).then((r) => r.data)
export const updateRoutine = (id, body) => http.put(`/routines/${id}`, body).then((r) => r.data)
export const setEnabled = (id, enabled) => http.patch(`/routines/${id}/enabled`, { enabled }).then((r) => r.data)
export const deleteRoutine = (id) => http.delete(`/routines/${id}`)
/** 지도 메인에 항상 표시 on/off */
export const setShowOnMap = (id, showOnMap) => http.patch(`/routines/${id}/show-on-map`, { showOnMap }).then((r) => r.data)
/** 등록 화면 2단계: 출발 장소 → 도착 장소 후보 경로 (카카오 호출, 버스 시작 경로 먼저) → { itineraries, incidents, source } */
export const getCandidates = (from, to) => http.post('/routines/candidates', { from, to }).then((r) => r.data)
/** 등록 화면 "예상 알림" — RoutineInput 을 그대로 보내고 저장하지 않는다 */
export const previewRoutine = (input) => http.post('/routines/preview', input).then((r) => r.data)
export const getStatus = (id) => http.get(`/routines/${id}/status`).then((r) => r.data)
/** 오늘만 대상 경로(+노선) 변경 */
export const setTarget = (id, itineraryId, routeId = null) => http.post(`/routines/${id}/target`, { itineraryId, routeId }).then((r) => r.data)
/** 비상 알림: 이 루틴의 출발 알림을 지금 보낸다 → 보낸 내용 { title, body, url } */
export const fireAlarm = (id) => http.post(`/routines/${id}/alarm`).then((r) => r.data)
export const departed = (id) => http.post(`/routines/${id}/departed`).then((r) => r.data)
export const boarding = (id, result) => http.post(`/routines/${id}/boarding`, { result }).then((r) => r.data) // BOARDED|MISSED|SKIPPED
