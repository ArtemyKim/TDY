// 사용자 API — 닉네임·비밀번호·알림 설정 변경, 회원 탈퇴 (API.md §1, FR-08, NFR-07)
import http from './http'

export const updateNickname = (nickname) => http.patch('/users/me/nickname', { nickname }).then((r) => r.data)
export const updatePassword = (currentPassword, newPassword) => http.patch('/users/me/password', { currentPassword, newPassword })
export const updateSettings = (partial) => http.patch('/users/me/settings', partial).then((r) => r.data) // { push, departAlarm, boardingCheck, alightAlarm } 일부
export const deleteMe = () => http.delete('/users/me')
