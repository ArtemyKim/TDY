// 챗봇(TDY 교통 도우미) 스토어 — 창 열림, 대화 기록(메뉴, 닫으면 초기화), 기능 안내 목록 (API.md §12-1)
// 기능 안내는 사용자가 기능 안내를 처음 볼 때 한 번만 받아 둔다 (창을 여는 것만으로는 호출하지 않음)
// 버스·정류장 조회(2-1): 검색·목록은 DB 전용, 도착은 고른 노선 1개만. 자동 재조회 없음 (새로고침 버튼만)
// 경로 찾기(2-3): 출발·도착을 한 카드에서 같이 입력받아 장소를 찾고(쪽마다 역·정류장 DB 먼저, 없을 때만 /search = TMAP 1회) 경로를 찾아(1회) 간단히 요약. 비로그인도 가능
// 루틴 브리핑(3단계): 로그인 필요. 루틴 목록(GET /routines, DB) → 고른 루틴 1개만 오늘 상태(GET /routines/{id}/status). 꺼짐·쉬는 요일이면 상태 조회 안 함
// AI(4단계): 입력 문장을 GET /assistant/understand 에 한 번 보내 기능·이름을 받는다. 실패·꺼짐이면 null (화면은 키워드 규칙으로)
import { defineStore } from 'pinia'
import { getAssistantFaq, searchStops, getAssistantArrival, getAssistantIntent } from '@/api/assistant'
import { searchStations } from '@/api/station'
import { search as searchAll } from '@/api/search'
import { getStop } from '@/api/stop'
import { findRoutes, getRoute, getRouteIncidents } from '@/api/route'
import { seoulDate } from '@/utils/time'
import { listIncidents } from '@/api/incident'
import { placeWords } from '@/assistant/intent'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useGeolocation } from '@/composables/useGeolocation'
import { listRoutines, getStatus } from '@/api/routine'
import { useAuthStore } from '@/stores/auth'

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

/** 요일 코드 (서버 루틴 days 값과 같은 형식, getDay() 순서) */
const DAY_CODES = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']

/** 오늘 브리핑할 수 없는 이유: 'disabled'(꺼짐) | 'rest'(오늘 쉬는 요일) | null(오늘 실행) */
export function routineOff(r) {
  if (!r.enabled) return 'disabled'
  return (r.days || []).includes(DAY_CODES[seoulDate().getDay()]) ? null : 'rest'
}

/** 루틴 오늘 상태 → 브리핑 카드 내용: 출발 시각, 오늘 탈 경로의 노선·호선, (실시간이면) 좌석·도착 문구, 이례상황 */
function briefingOf(st) {
  const cand = (st.candidates || []).find((c) => c.target) || st.candidates?.[0]
  const opt = cand?.routes?.find((x) => x.target) // 오늘 탈 노선 (첫 버스 구간)
  const it = (st.routine.itineraries || []).find((x) => x.id === cand?.itineraryId)
  const steps = (it?.itinerary?.legs || []).filter((l) => l.mode !== 'WALK')
    .map((l, k) => (k === 0 && l.mode === 'BUS' && opt ? legLabel({ number: opt.number }) : legLabel(l)))
  const seen = new Set()
  const incidents = (st.incidents || []).filter((i) => !seen.has(i.incidentId) && seen.add(i.incidentId))
  return {
    done: st.phase === 'DONE',
    departBy: st.departBy,
    steps,
    seat: opt?.live ? opt.reason : null, // 탑승 30분 전부터(실시간)만 좌석·도착 문구
    incidents,
    updatedAt: st.updatedAt,
    stale: st.stale,
  }
}

/** 입력한 이름으로 장소 후보 — 역·정류장(DB) 먼저, 하나도 없을 때만 장소 검색(/search, TMAP POI 1회) */
async function placesOf(q) {
  const [stations, stops] = await Promise.all([searchStations(q), searchStops(q)])
  const items = [
    ...stations.map((x) => ({ name: x.name, badge: '지하철', sub: x.line, p: { name: `${x.name}(지하철)`, lat: x.lat, lng: x.lng, type: 'STATION' } })),
    ...stops.map((x) => ({ name: x.name, badge: '정류장', sub: [x.stopNumber, x.direction && `${x.direction} 방면`].filter(Boolean).join(' · '), p: { name: `${x.name} 정류장`, lat: x.lat, lng: x.lng, type: 'STOP' } })),
  ].filter((i) => i.p.lat != null && i.p.lng != null).slice(0, MAX_RESULTS)
  if (items.length) return { items, fromPlaces: false }
  const r = await searchAll(q)
  const places = (r.places || []).filter((x) => x.lat != null && x.lng != null).slice(0, MAX_RESULTS)
    .map((x) => ({ name: x.name, badge: '장소', sub: x.address, p: { name: x.name, lat: x.lat, lng: x.lng, type: 'PLACE' } }))
  return { items: places, fromPlaces: places.length > 0 }
}

/** 고른 루틴의 브리핑 턴. 꺼짐·쉬는 요일이면 상태를 조회하지 않는다 */
async function briefingTurn(r) {
  const off = routineOff(r)
  if (off) return { screen: 'briefing', routine: r, off }
  return { screen: 'briefing', routine: r, off: null, ...briefingOf(await getStatus(r.id)) }
}

/** 대화 한 턴 = { user: 사용자 말풍선(없으면 null), screen, id?, candidates?, ... }
 *  screen: home|guide|feature|candidates|unknown|busSearch|busResults|stopRoutes|routeStops|arrival|incidents
 *          |routeInput|routePlaces|routeSummary|briefingLogin|briefingPick|briefing|hello|thanks|error */
const homeTurn = () => ({ user: null, screen: 'home' })

export const useAssistantStore = defineStore('assistant', {
  state: () => ({
    open: false,
    log: [homeTurn()],
    features: null, // GET /assistant/faq 의 features
    faqLoading: false,
    faqError: false,
    busy: false, // 버스·정류장 조회 중 (연달아 눌러도 한 번만)
    thinking: null, // AI 가 생각하는 중인 질문 (없으면 null)
  }),
  actions: {
    /** 창 열기·닫기. 닫으면 대화를 처음으로 되돌린다 (다시 열면 첫 화면) */
    toggle() {
      this.open = !this.open
      if (!this.open) this.reset()
    },
    /** 대화를 처음 화면으로 (창을 닫을 때) */
    reset() {
      this.log = [homeTurn()]
    },
    go(user, screen, extra = {}) {
      this.log.push({ user, screen, ...extra })
      if (screen === 'guide' || screen === 'feature') this.loadFaq()
    },
    back() {
      if (this.log.length > 1) this.log.pop()
    },
    /** [메뉴]: 지난 대화는 그대로 두고 맨 아래에 첫 화면 메뉴를 다시 띄운다 (바로 위가 이미 메뉴면 그대로) */
    menu() {
      if (this.log[this.log.length - 1].screen !== 'home') this.log.push(homeTurn())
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
    /** AI 로 문장 해석 (질문당 1회). 실패하면 null */
    async understand(text) {
      this.thinking = text
      try {
        return await getAssistantIntent(text)
      } catch (e) {
        return null
      } finally {
        this.thinking = null
      }
    },
    /** 정류장 이름·노선 번호 검색 (DB 전용). user = 말풍선 문구 (AI 로 왔으면 원래 문장) */
    searchBus(q, user = q) {
      return this.fetchTurn(user, async () => {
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
    /** 경로 찾기 시작: 출발지·도착지를 한 카드에서 같이 입력 (출발지는 내 위치도). oq·dq = AI 가 뽑은 이름을 미리 채움 */
    startRoute(user, oq = '', dq = '') {
      this.go(user, 'routeInput', { oq, dq, useMe: false })
    },
    /** 출발·도착 이름으로 장소 후보를 같이 찾는다. origin = 이름 또는 내 위치 { name, type:'ME' }.
     *  후보가 하나뿐인 쪽은 바로 고른 것으로 하고, 양쪽이 다 정해지면 바로 경로를 찾는다 */
    async findPlaces(origin, dq) {
      const me = typeof origin !== 'string'
      const before = this.log.length
      await this.fetchTurn(`${me ? origin.name : origin} → ${dq}`, async () => {
        const [o, d] = await Promise.all([me ? null : placesOf(origin), placesOf(dq)])
        return {
          screen: 'routePlaces',
          sides: { origin: me ? { me: true } : { q: origin, ...o }, dest: { q: dq, ...d } },
          origin: me ? origin : o.items.length === 1 ? o.items[0] : null,
          dest: d.items.length === 1 ? d.items[0] : null,
        }
      })
      const t = this.log[this.log.length - 1]
      if (this.log.length > before && t.screen === 'routePlaces' && t.origin && t.dest) this.findRoute(t.origin, t.dest)
    },
    /** 후보 고르기: side = 'origin' | 'dest'. 양쪽이 다 정해지면 경로 찾기 */
    pickPlace(turn, side, item) {
      turn[side] = item
      if (turn.origin && turn.dest) this.findRoute(turn.origin, turn.dest)
    },
    /** 경로 찾기 (POST /transit/routes 1회, 길찾기 화면의 [경로 찾기]와 같은 함수) → 요약. 결과는 search 스토어에 남아 길찾기 화면에서 이어 볼 수 있다 */
    findRoute(origin, dest) {
      return this.fetchTurn(`${origin.name} → ${dest.name}`, async () => {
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
    /** 루틴 브리핑 시작: 비로그인 → 로그인 안내, 루틴이 1개면 바로 브리핑, 아니면 고르기 */
    startBriefing(user) {
      if (!useAuthStore().isLoggedIn) return this.go(user, 'briefingLogin')
      return this.fetchTurn(user, async () => {
        const routines = await listRoutines()
        return routines.length === 1 ? briefingTurn(routines[0]) : { screen: 'briefingPick', routines }
      })
    },
    pickBriefing(r) {
      return this.fetchTurn(r.name, () => briefingTurn(r))
    },
    /** 브리핑 카드 [새로고침] — 같은 턴을 갱신 */
    async refreshBriefing(turn) {
      if (this.busy) return
      this.busy = true
      try {
        Object.assign(turn, briefingOf(await getStatus(turn.routine.id)), { error: null })
      } catch (e) {
        turn.error = e.message || '새로고침하지 못했어요'
      } finally {
        this.busy = false
      }
    },
  },
})
