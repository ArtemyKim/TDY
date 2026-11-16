// 메신저 스토어 — 내 주변(100m) 정류장 칩, 정류장별 메시지, 새 글 수 (API.md §12)
import { defineStore } from 'pinia'
import * as chatApi from '@/api/chat'
import { nearbyStops } from '@/api/stop'
import { distanceM } from '@/utils/geo'

export const useChatStore = defineStore('chat', {
  state: () => ({
    messages: [], // ChatMessage[] (현재 필터 기준)
    activeStops: [], // [{ stopId, name, count }] 24시간 안에 글이 있는 정류장 (새 글 수 표시용)
    nearStops: [], // 내 위치에서 반경 100m 안의 정류장 [{ stopId, name, lat, lng, distance }] — 글쓰기 가능 대상
    filter: null, // null = 기본(정류장 화면이면 그 정류장, 주변 화면이면 전체), 'ALL' = 주변 전체, 그 외 stopId
    loading: false,
  }),
  getters: {
    countOf: (s) => (stopId) => s.activeStops.find((a) => String(a.stopId) === String(stopId))?.count || 0,
    /** 주변 정류장 id 목록 ("전체" 탭 조회에 쓴다) */
    nearIds: (s) => s.nearStops.map((x) => String(x.stopId)),
    /** 내 위치에서 가장 가까운 정류장 — "전체" 탭에서 글을 쓰면 여기로 올라간다 */
    nearestStop: (s) => s.nearStops[0] || null,
    isNear: (s) => (stopId) => s.nearStops.some((x) => String(x.stopId) === String(stopId)),
  },
  actions: {
    async loadActiveStops() {
      try {
        this.activeStops = await chatApi.activeStops()
      } catch (e) {
        this.activeStops = []
      }
    },
    /**
     * 내 위치 반경 radius(기본 100m) 안의 정류장을 찾아 칩 목록을 만든다.
     * 서버 /stops 는 최소 반경이 넓을 수 있으므로 거리로 한 번 더 거른다.
     */
    async loadNearStops(pos, radius = 100) {
      if (!pos || pos.lat == null || pos.lng == null) {
        this.nearStops = []
        return []
      }
      try {
        const list = await nearbyStops(pos.lat, pos.lng, Math.max(radius, 100))
        this.nearStops = (list || [])
          .map((s) => ({ ...s, distance: distanceM(pos, { lat: s.lat, lng: s.lng }) }))
          .filter((s) => s.distance <= radius)
          .sort((a, b) => a.distance - b.distance)
      } catch (e) {
        this.nearStops = []
      }
      return this.nearStops
    },
    /** stopId 하나, 또는 stopIds 묶음(주변 전체). 둘 다 없으면 비운다 */
    async loadMessages({ stopId = null, stopIds = null } = {}) {
      this.loading = true
      try {
        if (stopId) this.messages = await chatApi.listMessages(stopId)
        else if (stopIds && stopIds.length) this.messages = await chatApi.listMessagesOf(stopIds)
        else this.messages = []
      } catch (e) {
        this.messages = []
      } finally {
        this.loading = false
      }
    },
    /** 새 글이 올라온 정류장의 "새 글 수"를 1 올린다 (매번 서버에 다시 묻지 않기 위해) */
    bumpCount(stopId, name) {
      if (stopId == null) return
      const row = this.activeStops.find((a) => String(a.stopId) === String(stopId))
      if (row) row.count = (row.count || 0) + 1
      else this.activeStops.push({ stopId: String(stopId), name: name || '', count: 1 })
    },
    /** 화면을 떠날 때 — 다음에 들어왔을 때 이전 위치의 글·정류장이 잠깐 보이지 않게 비운다 */
    clearView() {
      this.messages = []
      this.nearStops = []
      this.filter = null
      this.loading = false
    },
    /** STOMP 로 받은 메시지 추가 (중복 id 방지, 보고 있는 범위의 글만) */
    push(msg, allowedStopIds = null) {
      if (!msg || this.messages.some((m) => m.id === msg.id)) return
      if (allowedStopIds && !allowedStopIds.map(String).includes(String(msg.stopId))) return
      this.messages.push(msg)
    },
    /**
     * 내가 쓴 글 (서버가 작성자에게만 보낸 mine=true 사본).
     * 브로드캐스트가 먼저 와서 이미 목록에 있으면 그 글을 내 글로 올리고, 아직 없으면 추가한다.
     */
    upsertMine(msg, allowedStopIds = null) {
      if (!msg) return
      const i = this.messages.findIndex((m) => String(m.id) === String(msg.id))
      if (i >= 0) {
        this.messages[i] = { ...this.messages[i], mine: true }
        return
      }
      if (allowedStopIds && !allowedStopIds.map(String).includes(String(msg.stopId))) return
      this.messages.push({ ...msg, mine: true })
    },
  },
})
