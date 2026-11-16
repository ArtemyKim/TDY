// 챗봇(TDY 교통 도우미) 스토어 — 창 열림, 대화 기록(이전·처음으로), 기능 안내 목록 (API.md §12-1)
// 기능 안내는 사용자가 기능 안내를 처음 볼 때 한 번만 받아 둔다 (창을 여는 것만으로는 호출하지 않음)
import { defineStore } from 'pinia'
import { getAssistantFaq } from '@/api/assistant'

/** 대화 한 턴 = { user: 사용자 말풍선(없으면 null), screen: home|category|guide|feature|candidates|unknown, id?, candidates? } */
const homeTurn = () => ({ user: null, screen: 'home' })

export const useAssistantStore = defineStore('assistant', {
  state: () => ({
    open: false,
    log: [homeTurn()],
    features: null, // GET /assistant/faq 의 features
    faqLoading: false,
    faqError: false,
  }),
  actions: {
    toggle() {
      this.open = !this.open
    },
    go(user, screen, extra = {}) {
      this.log.push({ user, screen, ...extra })
      if (screen === 'guide' || screen === 'feature') this.loadFaq()
    },
    back() {
      if (this.log.length > 1) this.log.pop()
    },
    home() {
      this.log = [homeTurn()]
    },
    async loadFaq() {
      if (this.features || this.faqLoading) return
      this.faqLoading = true
      this.faqError = false
      try {
        this.features = (await getAssistantFaq()).features
      } catch (e) {
        this.faqError = true
      } finally {
        this.faqLoading = false
      }
    },
  },
})
