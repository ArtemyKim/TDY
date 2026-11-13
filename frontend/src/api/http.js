// Axios 인스턴스 — baseURL, JWT 자동 첨부, 401 시 로그아웃·로그인 화면 이동 (FR-08, NFR-03)
import axios from 'axios'

export const API_BASE = import.meta.env.VITE_API_BASE || 'http://localhost:8080/api'

const http = axios.create({
  baseURL: API_BASE,
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
})

// 요청 인터셉터: localStorage 의 토큰을 Authorization 헤더로 붙인다
// (auth store 를 직접 import 하면 순환참조가 생겨 localStorage 를 바로 읽는다)
http.interceptors.request.use((config) => {
  try {
    const token = localStorage.getItem('tdy.token')
    if (token) config.headers.Authorization = `Bearer ${token}`
  } catch (e) {
    /* 프라이빗 모드 등에서 localStorage 접근 실패 시 무시 */
  }
  return config
})

// 응답 인터셉터: 401 이면 토큰 제거 후 로그인 화면으로. 에러는 { code, message } 형태로 정규화
http.interceptors.response.use(
  (res) => res,
  (error) => {
    const status = error.response?.status
    const data = error.response?.data || {}
    const normalized = {
      status,
      code: data.code || (status ? `HTTP_${status}` : 'NETWORK_ERROR'),
      message: data.message || (status ? `요청 실패 (${status})` : '서버에 연결할 수 없어요'),
      raw: error,
    }
    // 로그인/가입/내정보(복원) 요청의 401 은 호출한 쪽이 직접 처리한다 (로그인 실패를 리다이렉트로 만들면 안 됨)
    const url = error.config?.url || ''
    const isAuthCall = url.includes('/auth/')
    if (status === 401 && !isAuthCall) {
      try {
        localStorage.removeItem('tdy.token')
      } catch (e) { /* ignore */ }
      // auth store 로 알리기 위해 전역 이벤트 발행 (stores/auth.js 에서 수신)
      window.dispatchEvent(new CustomEvent('tdy:unauthorized'))
      const here = window.location.pathname + window.location.search
      if (!here.startsWith('/login')) {
        window.location.assign(`/login?next=${encodeURIComponent(here)}`)
      }
    }
    return Promise.reject(normalized)
  },
)

export default http
