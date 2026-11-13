// 계정 API — 아이디 중복확인·가입·로그인·내 정보·비밀번호 찾기 (API.md §1, FR-08)
import http from './http'

export const checkId = (loginId) => http.get('/auth/check-id', { params: { loginId } }).then((r) => r.data)
export const signup = (body) => http.post('/auth/signup', body).then((r) => r.data) // { loginId, password, email, nickname, agreeLocation }
export const login = (body) => http.post('/auth/login', body).then((r) => r.data) // { loginId, password }
export const me = () => http.get('/auth/me').then((r) => r.data)
export const requestPasswordReset = (body) => http.post('/auth/password-reset/request', body) // { loginId, email }
export const confirmPasswordReset = (body) => http.post('/auth/password-reset/confirm', body) // { token, newPassword }
