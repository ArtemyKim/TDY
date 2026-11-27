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
    templates: [], // 원탭 메시지 문구 [{ kind, label, needsRoute, validMin }] — 서버가 준다
    kinds: [], // 직접 쓸 때 고르는 종류 [{ kind, label, validMin }] — 첫 번째가 기본값(일반글)
    me: null, // 내 참여 상태 (신뢰도 구간·광고 제거권·이번 주 집계). 비회원은 null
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
        // withDirection: 같은 이름 정류장이 여러 개일 때 "구로구청 → 구로고등학교" 처럼 방면으로 구분하기 위해
        const list = await nearbyStops(pos.lat, pos.lng, Math.max(radius, 100), true)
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
    /** STOMP 로 받은 메시지 추가 (중복 id 방지, 보고 있는 범위의 글만) */
    push(msg, allowedStopIds = null) {
      if (!msg || this.messages.some((m) => m.id === msg.id)) return
      if (allowedStopIds && !allowedStopIds.map(String).includes(String(msg.stopId))) return
      this.messages.push(msg)
    },
    /**
     * 내가 쓴 글 (서버가 작성자에게만 보내 주는 mine=true 사본).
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
    /** 글쓰기 선택지 (직접 쓸 때 고르는 종류 + 원탭 문구). 유효시간을 서버가 정하므로 받아서 쓴다 */
    async loadTemplates() {
      try {
        const r = await chatApi.templates()
        this.templates = r?.templates || []
        this.kinds = r?.kinds || []
      } catch (e) {
        this.templates = []
        this.kinds = []
      }
    },
    /** 내 참여 상태 — 로그인한 사람만 */
    async loadMe() {
      try {
        this.me = await chatApi.myChatStatus()
      } catch (e) {
        this.me = null
      }
      return this.me
    },
    /**
     * 👍 도움됐어요 토글 — 누르면 1 올라가고, 한 번 더 누르면 취소된다 (한 계정이 한 번까지).
     * @returns {string} 빈 문자열이면 성공, 아니면 사용자에게 보여 줄 오류 문구
     */
    async toggleLike(id) {
      const m = this.messages.find((x) => String(x.id) === String(id))
      if (!m || m.mine) return ''
      try {
        const r = m.liked ? await chatApi.unlikeMessage(id) : await chatApi.likeMessage(id)
        this.applyLike(r)
        m.liked = !!r.liked
        return ''
      } catch (e) {
        return e?.response?.data?.message || '도움됐어요를 바꿀 수 없었어요'
      }
    },
    /**
     * 내가 쓴 글 지우기 — 서버가 글쓴이인지 확인한다. 되돌리기는 없다
     * @returns {string} 빈 문자열이면 성공, 아니면 사용자에게 보여 줄 오류 문구
     */
    async removeMessage(id) {
      try {
        await chatApi.deleteMessage(id)
        this.applyDeleted({ id })
        return ''
      } catch (e) {
        return e?.response?.data?.message || '글을 지우지 못했어요'
      }
    },
    /** 누군가 글을 지웠을 때 목록에서 뺀다 (/topic/chat/deleted, 내가 지운 경우도 같은 길로) */
    applyDeleted(r) {
      if (!r || r.id == null) return
      this.messages = this.messages.filter((m) => String(m.id) !== String(r.id))
    },
    /** 다른 사람이 누른 👍 수 반영 (/topic/chat/likes). liked 는 보는 사람마다 달라 건드리지 않는다 */
    applyLike(r) {
      if (!r || r.id == null) return
      const m = this.messages.find((x) => String(x.id) === String(r.id))
      if (m && r.likeCount != null) m.likeCount = r.likeCount
    },
    /** 화면을 떠날 때 — 다시 들어왔을 때 이전 위치의 글·정류장이 잠깐 보이지 않게 비운다 */
    clearView() {
      this.messages = []
      this.nearStops = []
      this.filter = null
      this.loading = false
    },
  },
})
