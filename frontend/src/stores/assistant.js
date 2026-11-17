// 챗봇(TDY 교통 도우미) 스토어 — 창 열림, 대화 기록(이전·처음으로), 기능 안내 목록 (API.md §12-1)
// 기능 안내는 사용자가 기능 안내를 처음 볼 때 한 번만 받아 둔다 (창을 여는 것만으로는 호출하지 않음)
// 버스·정류장 조회(2-1): 검색·목록은 DB 전용, 도착은 고른 노선 1개만. 자동 재조회 없음 (새로고침 버튼만)
// 경로 찾기(2-3): 출발·도착을 입력받아 장소를 찾고(역·정류장 DB 먼저, 없을 때만 /search = TMAP 1회) 경로를 찾아(1회) 간단히 요약. 비로그인도 가능
import { defineStore } from 'pinia'
import { getAssistantFaq, searchStops, getAssistantArrival } from '@/api/assistant'
import { searchStations } from '@/api/station'
import { search as searchAll } from '@/api/search'
import { getStop } from '@/api/stop'
import { findRoutes, getRoute, getRouteIncidents } from '@/api/route'
import { listIncidents } from '@/api/incident'
import { placeWords } from '@/assistant/intent'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useGeolocation } from '@/composables/useGeolocation'

/** 결과 목록 최대 개수 (정류장·노선 각각) */
const MAX_RESULTS = 5
/** 경로 요약에 보여 줄 경로 수 */
const MAX_SUMMARY = 3


/** 경로 구간 이름: 버스는 번호(숫자로 끝나면 "번"), 지하철은 호선. 도보는 요약에서 뺀다 */
function legLabel(l) {
  if (l.mode === 'SUBWAY') return l.line || '지하철'
  const n = String(l.number || '버스')
  return /\d$/.test(n) ? `${n}번` : n
}

/** 대화 한 턴 = { user: 사용자 말풍선(없으면 null), screen, id?, candidates?, ... }
 *  screen: home|category|guide|feature|candidates|unknown|busSearch|busResults|stopRoutes|routeStops|arrival|incidents
 *          |routeInput|routePlaces|routeSummary|error */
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
    /** 오늘 이례상황 (DB, 지나간 것 제외). 입력에 장소 단어가 있으면 제목·장소에 그 단어가 든 것만.
     *  direct = 목록을 바로 보여 줌 ([오늘 이례상황 보기]·[오늘 전체 보기] 버튼). 아니면 장소 관련 것이 없을 때 건수 + [오늘 전체 보기] 먼저 */
    showIncidents(user, text = '', direct = false) {
      return this.fetchTurn(user, async () => {
        const all = await listIncidents({ active: true })
        const words = placeWords(text)
        const items = words.length ? all.filter((i) => words.some((w) => `${i.title || ''} ${i.placeText || ''}`.includes(w))) : all
        return { screen: 'incidents', words, items, all, direct }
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
    /** 경로 찾기 시작: 출발지 입력 (내 위치 버튼도) */
    startRoute(user) {
      this.go(user, 'routeInput', { step: 'origin' })
    },
    /** 입력한 이름으로 장소 후보 — 역·정류장(DB) 먼저, 하나도 없을 때만 장소 검색(/search, TMAP POI 1회) */
    findPlaces(turn, q) {
      return this.fetchTurn(q, async () => {
        const [stations, stops] = await Promise.all([searchStations(q), searchStops(q)])
        let items = [
          ...stations.map((x) => ({ name: x.name, badge: '지하철', sub: x.line, p: { name: `${x.name}(지하철)`, lat: x.lat, lng: x.lng, type: 'STATION' } })),
          ...stops.map((x) => ({ name: x.name, badge: '정류장', sub: [x.stopNumber, x.direction && `${x.direction} 방면`].filter(Boolean).join(' · '), p: { name: `${x.name} 정류장`, lat: x.lat, lng: x.lng, type: 'STOP' } })),
        ].filter((i) => i.p.lat != null && i.p.lng != null).slice(0, MAX_RESULTS)
        let fromPlaces = false
        if (!items.length) {
          const r = await searchAll(q)
          items = (r.places || []).filter((x) => x.lat != null && x.lng != null).slice(0, MAX_RESULTS)
            .map((x) => ({ name: x.name, badge: '장소', sub: x.address, p: { name: x.name, lat: x.lat, lng: x.lng, type: 'PLACE' } }))
          fromPlaces = items.length > 0
        }
        return { screen: 'routePlaces', step: turn.step, origin: turn.origin, items, fromPlaces }
      })
    },
    /** 후보를 고르면: 출발지 → 도착지 입력으로, 도착지 → 경로 찾기. item = { name, p } 또는 내 위치 { name, type:'ME' } */
    pickPlace(turn, item) {
      if (turn.step === 'origin') this.go(item.name, 'routeInput', { step: 'dest', origin: item })
      else this.findRoute(turn.origin, item)
    },
    /** 경로 찾기 (POST /transit/routes 1회, 길찾기 화면의 [경로 찾기]와 같은 함수) → 요약. 결과는 search 스토어에 남아 길찾기 화면에서 이어 볼 수 있다 */
    findRoute(origin, dest) {
      return this.fetchTurn(dest.name, async () => {
        if (origin.type !== 'ME' && origin.p.name === dest.p.name) throw new Error('출발지와 도착지가 같아요')
        let start = origin.p
        if (origin.type === 'ME') {
          const pos = await useGeolocation().locate()
          if (pos.fallback) throw new Error('현재 위치를 가져오지 못했어요')
          start = { ...MY_LOCATION, lat: pos.lat, lng: pos.lng }
        }
        const search = useSearchStore()
        search.setOrigin(start)
        search.setDest(dest.p)
        const list = await search.findRoutes()
        return {
          screen: 'routeSummary',
          from: origin.name,
          to: dest.name,
          total: list.length,
          items: list.slice(0, MAX_SUMMARY).map((it) => ({ totalMin: it.totalMin, steps: (it.legs || []).filter((l) => l.mode !== 'WALK').map(legLabel) })),
        }
      })
    },
  },
})
