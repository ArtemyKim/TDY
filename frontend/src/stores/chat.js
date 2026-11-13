// 메신저 스토어 — 정류장별 메시지, 글 있는 정류장 목록(필터 칩), 정류장별 새 글 수 (API.md §12)
import { defineStore } from 'pinia'
import * as chatApi from '@/api/chat'

export const useChatStore = defineStore('chat', {
  state: () => ({
    messages: [], // ChatMessage[] (현재 필터 기준)
    activeStops: [], // [{ stopId, name, count }]
    filter: null, // null = 현재 정류장, 'ALL' = 전체, 그 외 stopId
    loading: false,
  }),
  getters: {
    countOf: (s) => (stopId) => s.activeStops.find((a) => String(a.stopId) === String(stopId))?.count || 0,
  },
  actions: {
    async loadActiveStops() {
      try {
        this.activeStops = await chatApi.activeStops()
      } catch (e) {
        this.activeStops = []
      }
    },
    /** stopId 가 null 이면 전체 */
    async loadMessages(stopId) {
      this.loading = true
      try {
        this.messages = await chatApi.listMessages(stopId)
      } catch (e) {
        this.messages = []
      } finally {
        this.loading = false
      }
    },
    /** STOMP 로 받은 메시지 추가 (중복 id 방지) */
    push(msg) {
      if (!msg || this.messages.some((m) => m.id === msg.id)) return
      this.messages.push(msg)
    },
  },
})
