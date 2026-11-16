// 챗봇(TDY 교통 도우미) 스토어 — 창 열림, 대화 기록(이전·처음으로), 기능 안내 목록 (API.md §12-1)
// 기능 안내는 사용자가 기능 안내를 처음 볼 때 한 번만 받아 둔다 (창을 여는 것만으로는 호출하지 않음)
// 버스·정류장 조회(2-1): 검색·목록은 DB 전용, 도착은 고른 노선 1개만. 자동 재조회 없음 (새로고침 버튼만)
import { defineStore } from 'pinia'
import { getAssistantFaq, searchStops, getAssistantArrival } from '@/api/assistant'
import { getStop } from '@/api/stop'
import { findRoutes, getRoute, getRouteIncidents } from '@/api/route'
import { listIncidents } from '@/api/incident'
import { placeWords } from '@/assistant/intent'

/** 결과 목록 최대 개수 (정류장·노선 각각) */
const MAX_RESULTS = 5

/** 대화 한 턴 = { user: 사용자 말풍선(없으면 null), screen, id?, candidates?, ... }
 *  screen: home|category|guide|feature|candidates|unknown|busSearch|busResults|stopRoutes|routeStops|arrival|incidents|error */
const homeTurn = () => ({ user: null, screen: 'home' })

export const useAssistantStore = defineStore('assistant', {
  state: () => ({
    open: false,
    log: [homeTurn()],
    features: null, // GET /assistant/faq 의 features
    faqLoading: false,
    faqError: false,
    busy: false, // 버스·정류장 조회 중 (연달아 눌러도 한 번만)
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
    /** 불러온 결과로 새 턴을 만든다. 실패하면 error 턴 */
    async fetchTurn(user, load) {
      if (this.busy) return
      this.busy = true
      try {
        const { screen, ...extra } = await load()
        this.go(user, screen, extra)
      } catch (e) {
        this.go(user, 'error', { message: e.message || '불러오지 못했어요' })
      } finally {
        this.busy = false
      }
    },
    /** 정류장 이름·노선 번호 검색 (DB 전용) */
    searchBus(q) {
      return this.fetchTurn(q, async () => {
        const [found, routes] = await Promise.all([searchStops(q), findRoutes(q)])
        let stops = found
        let retried = null
        // "○○역" 으로 정류장이 없을 때만 "역" 을 뺀 이름으로 한 번 더 찾는다 (예: 고촌역 → 고촌. 정류장 이름엔 "역" 이 없는 경우가 있음)
        if (!stops.length && q.length > 2 && q.endsWith('역')) {
          stops = await searchStops(q.slice(0, -1))
          if (stops.length) retried = q.slice(0, -1)
        }
        return { screen: 'busResults', stops: stops.slice(0, MAX_RESULTS), routes: routes.slice(0, MAX_RESULTS), retried }
      })
    },
    /** 정류장 → 그 정류장을 지나는 노선 */
    pickStop(stop) {
      return this.fetchTurn(stop.name, async () => ({ screen: 'stopRoutes', stop, routes: (await getStop(stop.stopId)).routes || [] }))
    },
    /** 노선 → 그 노선의 정류장 (화면에서 이름으로 걸러 본다) */
    pickRoute(route) {
      return this.fetchTurn(`${route.number}번`, async () => ({ screen: 'routeStops', route, stops: (await getRoute(route.routeId)).stops || [], filter: '' }))
    },
    /** 노선 + 정류장 → 도착 카드 (+ 오늘 이 노선 이례상황, DB) */
    pickArrival(route, stop) {
      return this.fetchTurn(`${route.number}번 · ${stop.name}`, async () => {
        const [data, impacts] = await Promise.all([getAssistantArrival(route.routeId, stop.stopId), getRouteIncidents(route.routeId)])
        const seen = new Set()
        const incidents = impacts.filter((i) => !seen.has(i.incidentId) && seen.add(i.incidentId)) // 이례상황 하나에 영향 구간이 여럿일 수 있어 한 번씩만
        return { screen: 'arrival', route, stop, data, incidents }
      })
    },
    /** 오늘 이례상황 (DB, 지나간 것 제외). 입력에 장소 단어가 있으면 제목·장소에 그 단어가 든 것만 */
    showIncidents(user, text = '') {
      return this.fetchTurn(user, async () => {
        const all = await listIncidents({ active: true })
        const words = placeWords(text)
        const items = words.length ? all.filter((i) => words.some((w) => `${i.title || ''} ${i.placeText || ''}`.includes(w))) : all
        return { screen: 'incidents', words, items, all }
      })
    },
    /** 도착 카드 [새로고침] — 같은 턴을 갱신 (새 턴을 만들지 않음) */
    async refreshArrival(turn) {
      if (this.busy) return
      this.busy = true
      try {
        turn.data = await getAssistantArrival(turn.route.routeId, turn.stop.stopId)
        turn.error = null
      } catch (e) {
        turn.error = e.message || '새로고침하지 못했어요'
      } finally {
        this.busy = false
      }
    },
  },
})
