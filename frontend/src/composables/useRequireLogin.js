// 로그인 필요 동작 가드 — 비회원이면 토스트 "로그인이 필요해요" 후 /login?next= 로 보내고 false (DESIGN.md §4, FR-08)
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'

export function useRequireLogin() {
  const router = useRouter()
  const route = useRoute()
  const auth = useAuthStore()
  const { toast } = useToast()

  /**
   * @param {string} [next] 로그인 후 돌아올 경로 (기본: 현재 화면)
   * @returns {boolean} 로그인 상태면 true
   */
  function requireLogin(next) {
    if (auth.isLoggedIn) return true
    toast('로그인이 필요해요')
    router.push({ name: 'login', query: { next: next || route.fullPath } })
    return false
  }
  return { requireLogin, isLoggedIn: () => auth.isLoggedIn }
}
