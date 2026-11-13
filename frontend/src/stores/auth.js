// 인증 스토어 — JWT 토큰(localStorage 'tdy.token') 보관, 사용자 정보·알림 설정, 로그인/가입/로그아웃/복원/탈퇴 (FR-08, NFR-07)
import { defineStore } from 'pinia'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'

const TOKEN_KEY = 'tdy.token'

function readToken() {
  try {
    return localStorage.getItem(TOKEN_KEY) || ''
  } catch (e) {
    return ''
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: readToken(),
    user: null, // User = { id, loginId, nickname, email, role, settings:{ push, departAlarm, boardingCheck, alightAlarm } }
    restoring: false,
  }),
  getters: {
    isLoggedIn: (s) => !!s.token && !!s.user,
    nickname: (s) => s.user?.nickname || '',
    settings: (s) => s.user?.settings || { push: true, departAlarm: true, boardingCheck: true, alightAlarm: true },
  },
  actions: {
    setToken(token) {
      this.token = token || ''
      try {
        if (token) localStorage.setItem(TOKEN_KEY, token)
        else localStorage.removeItem(TOKEN_KEY)
      } catch (e) {
        /* ignore */
      }
    },
    /** 앱 시작 시 저장된 토큰으로 /auth/me 호출해 사용자 복원 */
    async restore() {
      // http.js 가 401 을 받으면 이 이벤트를 쏜다 → 스토어 상태도 비운다
      window.addEventListener('tdy:unauthorized', () => this.clear())
      if (!this.token) return
      this.restoring = true
      try {
        this.user = await authApi.me()
      } catch (e) {
        // 만료/무효 토큰 → 비회원으로 시작
        this.setToken('')
        this.user = null
      } finally {
        this.restoring = false
      }
    },
    async login(loginId, password) {
      const { accessToken, user } = await authApi.login({ loginId, password })
      this.setToken(accessToken)
      this.user = user
      return user
    },
    /** 가입 즉시 로그인 (201 { accessToken, user }) */
    async signup(body) {
      const { accessToken, user } = await authApi.signup(body)
      this.setToken(accessToken)
      this.user = user
      return user
    },
    async updateNickname(nickname) {
      this.user = await userApi.updateNickname(nickname)
    },
    async updateSettings(partial) {
      this.user = await userApi.updateSettings(partial)
    },
    clear() {
      this.setToken('')
      this.user = null
    },
    logout() {
      this.clear()
    },
    async deleteAccount() {
      await userApi.deleteMe()
      this.clear()
    },
  },
})
