// 사용자 API — 비밀번호·알림 설정 변경, 회원 탈퇴 (API.md §1, FR-08, NFR-07)
// 닉네임 변경(PATCH /users/me/nickname)은 화면에서 뺐다 — 서버 엔드포인트는 남아 있다
import http from './http'

export const updatePassword = (currentPassword, newPassword) => http.patch('/users/me/password', { currentPassword, newPassword })
export const updateSettings = (partial) => http.patch('/users/me/settings', partial).then((r) => r.data) // { push, departAlarm, boardingCheck, alightAlarm } 일부
export const deleteMe = () => http.delete('/users/me')
