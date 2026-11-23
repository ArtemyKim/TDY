// 챗봇(TDY 교통 도우미) 스토어 — 창 열림, 대화 기록(메뉴, 닫으면 초기화), 기능 안내 목록 (API.md §12-1)
// 기능 안내는 사용자가 기능 안내를 처음 볼 때 한 번만 받아 둔다 (창을 여는 것만으로는 호출하지 않음)
// 버스·정류장 조회(2-1): 검색칸 자동완성·목록은 DB 전용, 도착은 고른 노선 1개만. 자동 재조회 없음 (새로고침 버튼만)
// 경로 찾기(2-3): 출발·도착 칸마다 자동완성(역·정류장 DB 전용, 건물·가게는 [장소로 찾기]를 누를 때만 /search 1회)으로 고르고 경로를 찾아(1회) 챗봇 안에서만 요약. 비로그인도 가능
//   좌측 길찾기(search 스토어)는 [경로 검색]을 눌렀을 때만 바꾼다 (받아 둔 결과를 넘겨 경로 API 는 다시 안 부름)
// 루틴 브리핑(3단계): 로그인 필요. 루틴 목록(GET /routines, DB) → 고른 루틴 1개만 오늘 상태(GET /routines/{id}/status). 꺼짐·쉬는 요일이면 상태 조회 안 함
// AI(4단계): 입력 문장을 GET /assistant/understand 에 한 번 보내 기능·이름을 받는다. 실패·꺼짐이면 null (화면은 키워드 규칙으로)
import { defineStore } from 'pinia'
import { getAssistantFaq, searchStops, getAssistantArrival, getAssistantIntent } from '@/api/assistant'
import { searchStations } from '@/api/station'
import { search as searchAll } from '@/api/search'
import { getStop } from '@/api/stop'
import { findRoutes, getRoute, getRouteIncidents } from '@/api/route'
import { findTransitRoutes } from '@/api/transit'
import { listIncidents } from '@/api/incident'
import { placeWords } from '@/assistant/intent'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useGeolocation } from '@/composables/useGeolocation'
import { listRoutines, getStatus } from '@/api/routine'
import { useAuthStore } from '@/stores/auth'

/** 결과 목록 최대 개수 (정류장·노선 각각) */
const MAX_RESULTS = 5
/** 경로 요약에 처음 보여 줄 경로 수 (나머지는 [더보기]) */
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
  return (r.days || []).includes(DAY_CODES[new Date().getDay()]) ? null : 'rest'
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

/** 정류장 이름·노선 번호로 찾기 (DB 전용) — 결과 목록(searchBus)이 쓴다.
 *  routeOnly: AI 가 노선 번호로 뽑은 값 → 정류장(번호가 같은 정류장이 걸림)은 빼고, 번호가 정확히 같은 노선이 있으면 그것만 (1004 → 1004-1 빼기).
 *  express: 문장에 "광역"이 있었으면 광역 노선이 있을 때 그것만 */
async function busLookup(q, { routeOnly = false, express = false } = {}) {
  const [{ stops, retried }, routes] = await Promise.all([routeOnly ? { stops: [], retried: null } : stopLookup(q), findRoutes(q)])
  let list = routes
  if (routeOnly) {
    const exact = list.filter((r) => r.number === q)
    if (exact.length) list = exact
  }
  if (express) {
    const ex = list.filter(isExpress)
    if (ex.length) list = ex
  }
  return { stops, routes: list.slice(0, MAX_RESULTS), retried }
}

/** 정류장 이름으로 찾기 (DB) — 앞쪽 MAX_RESULTS 개 */
async function stopLookup(q) {
  let stops = await searchStops(q)
  let retried = null
  // "○○역" 으로 정류장이 없을 때만 "역" 을 뺀 이름으로 한 번 더 찾는다 (예: 고촌역 → 고촌. 정류장 이름엔 "역" 이 없는 경우가 있음)
  if (!stops.length && q.length > 2 && q.endsWith('역')) {
    stops = await searchStops(q.slice(0, -1))
    if (stops.length) retried = q.slice(0, -1)
  }
  return { stops: stops.slice(0, MAX_RESULTS), retried }
}

/** 서버는 문장에서 숫자 부분만 번호로 뽑는다 ("구로11" → 11). 문장에서 그 번호 바로 앞에 한글이 붙어 있고
 *  그 이름의 노선이 실제로 있으면(DB 1회) 한글까지 붙은 번호로 ("구로11", "동작A01"). 없으면 그대로 ("광역버스1004" → 1004) */
async function fullRouteNo(number, text) {
  const m = text.match(new RegExp(`(?:^|\\s)([가-힣]{1,4}${number.replace(/[.*+?^${}()|[\]\\-]/g, '\\$&')})`, 'i'))
  if (!m) return number
  try {
    const hit = (await findRoutes(m[1])).find((r) => (r.number || '').toUpperCase() === m[1].toUpperCase())
    return hit ? hit.number : number
  } catch (e) {
    return number
  }
}

/** 노선 번호의 핵심: 괄호 설명과 앞 영문자 한 글자를 뺀 것 ("P9501(출근)" → "9501", "M6117" → "6117") */
/** 화면의 버스 이름: 숫자로 끝나면 "번"을 붙인다 ("1004번", "P9501(출근)") — legLabel 과 같은 규칙 */
export const busNo = (n) => (/\d$/.test(n) ? `${n}번` : n)
const coreNo = (n) => (n || '').replace(/\(.*?\)/g, '').replace(/^[A-Za-z]/, '')

/** 광역버스인지 (노선 type 예: 광역직행) */
const isExpress = (r) => /광역/.test(r.type || '')

/** 노선 + 정류장 → 도착 카드 턴 (+ 오늘 이 노선 이례상황, DB). 도착은 이 노선 1개만 실시간 */
async function arrivalTurn(route, stop) {
  const [data, impacts] = await Promise.all([getAssistantArrival(route.routeId, stop.stopId), getRouteIncidents(route.routeId)])
  const seen = new Set()
  const incidents = impacts.filter((i) => !seen.has(i.incidentId) && seen.add(i.incidentId)) // 이례상황 하나에 영향 구간이 여럿일 수 있어 한 번씩만
  return { screen: 'arrival', route, stop, data, incidents }
}

/** 입력한 이름으로 역·정류장 후보 (DB 전용) */
async function placesOf(q) {
  const [stations, stops] = await Promise.all([searchStations(q), searchStops(q)])
  const items = [
    ...stations.map((x) => ({ name: x.name, badge: '지하철', sub: x.line, p: { name: `${x.name}(지하철)`, lat: x.lat, lng: x.lng, type: 'STATION' } })),
    ...stops.map((x) => ({ name: x.name, badge: '정류장', sub: [x.stopNumber, x.direction && `${x.direction} 방면`].filter(Boolean).join(' · '), p: { name: `${x.name} 정류장`, lat: x.lat, lng: x.lng, type: 'STOP' } })),
  ].filter((i) => i.p.lat != null && i.p.lng != null).slice(0, MAX_RESULTS)
  return { items }
}

/** 건물·가게 같은 장소 후보 — [장소로 찾기]를 눌렀을 때만 (/search, TMAP POI 1회) */
async function poisOf(q) {
  const r = await searchAll(q)
  return (r.places || []).filter((x) => x.lat != null && x.lng != null).slice(0, MAX_RESULTS)
    .map((x) => ({ name: x.name, badge: '장소', sub: x.address, p: { name: x.name, lat: x.lat, lng: x.lng, type: 'PLACE' } }))
}

/** 고른 루틴의 브리핑 턴. 꺼짐·쉬는 요일이면 상태를 조회하지 않는다 */
async function briefingTurn(r) {
  const off = routineOff(r)
  if (off) return { screen: 'briefing', routine: r, off }
  return { screen: 'briefing', routine: r, off: null, ...briefingOf(await getStatus(r.id)) }
}

/** 대화 한 턴 = { user: 사용자 말풍선(없으면 null), screen, id?, candidates?, ... }
 *  screen: home|guide|feature|candidates|unknown|busSearch|busResults|busAt|stopRoutes|routeStops|arrival|incidents
 *          |routeInput|routeSummary|briefingLogin|briefingPick|briefing|hello|thanks|error */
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
    /** 정류장 이름·노선 번호 검색 → 결과 목록 턴 (AI 가 번호·장소를 뽑았을 때). user = 말풍선 문구 (AI 로 왔으면 원래 문장),
     *  opts = busLookup 의 { routeOnly, express } */
    searchBus(q, user = q, opts = {}) {
      return this.fetchTurn(user, async () => ({ screen: 'busResults', ...(await busLookup(q, opts)) }))
    },
    /** 버스·정류장 조회 시작: 버스 번호·정류장 이름을 한 카드에서 같이 입력 (칸마다 자동완성, 하나만 입력해도 됨).
     *  nq·sq = 칸의 글자, route·stop = 자동완성에서 고른 노선·정류장, sugg = 칸별 후보 ([] 없음 · null 못 찾음) */
    startBusSearch(user) {
      this.go(user, 'busSearch', { nq: '', sq: '', route: null, stop: null, sugg: { route: [], stop: [] } })
    },
    /** 버스·정류장 칸 자동완성 (DB 전용): 번호 칸은 노선(번호가 같은 것 먼저), 정류장 칸은 정류장. 그새 칸의 글자가 바뀌었으면 버린다 */
    async suggestBus(turn, field, q) {
      let items = []
      try {
        items = field === 'route' ? (await findRoutes(q.trim())).slice(0, MAX_RESULTS) : (await stopLookup(q.trim())).stops
      } catch (e) {
        items = []
      }
      if (turn[field === 'route' ? 'nq' : 'sq'] !== q) return
      turn.sugg[field] = items.length ? items : null
    },
    /** 자동완성에서 고르기: 칸에 번호·이름을 넣고 후보 목록을 닫는다 */
    pickBusSuggestion(turn, field, item) {
      turn[field] = item
      if (field === 'route') turn.nq = item.number
      else turn.sq = item.name
      turn.sugg[field] = []
    },
    /** 버스·정류장 조회 카드 제출. 둘 다 → 그 정류장을 지나는 그 번호(findBusAt, 고른 노선·정류장이 있으면 그것으로 좁힘) /
     *  번호만 → 고른 노선이면 바로 정류장 목록, 아니면 번호가 같은 노선 목록 / 정류장만 → 고른 정류장이면 바로 지나는 노선, 아니면 결과 목록 */
    findBus(turn) {
      const n = turn.nq.trim().replace(/번$/, '')
      const s = turn.sq.trim()
      if (n && s) return this.findBusAt(turn.route ? turn.route.number : n, s, `${busNo(n)} · ${s}`, { routeId: turn.route?.routeId, stop: turn.stop })
      if (n) return turn.route ? this.pickRoute(turn.route) : this.searchBus(n, busNo(n), { routeOnly: true })
      if (s) return turn.stop ? this.pickStop(turn.stop) : this.searchBus(s)
    },
    /** 정류장 → 그 정류장을 지나는 노선 */
    pickStop(stop) {
      return this.fetchTurn(stop.name, async () => ({ screen: 'stopRoutes', stop, routes: (await getStop(stop.stopId)).routes || [] }))
    },
    /** 노선 → 그 노선의 정류장 (화면에서 이름으로 걸러 본다) */
    pickRoute(route) {
      return this.fetchTurn(busNo(route.number), async () => ({ screen: 'routeStops', route, stops: (await getRoute(route.routeId)).stops || [], filter: '' }))
    },
    /** AI 가 버스조회로 고른 문장: 번호 다듬기(fullRouteNo) → 정류장+번호면 findBusAt / 번호만이면 노선 / 정류장만이면 결과 목록 / 둘 다 없으면 검색 카드.
     *  express = 문장에 "광역" ("1004번 광역버스" → 광역 노선만) */
    async busIntent(ai, user) {
      const express = /광역/.test(user)
      const number = ai.route ? await fullRouteNo(ai.route, user) : null
      if (number && ai.place) return this.findBusAt(number, ai.place, user, { express }) // 그 정류장을 지나는 그 번호만
      if (number) return this.searchBus(number, user, { routeOnly: true, express }) // 번호만: 노선만 (번호가 같은 정류장은 빼기)
      if (ai.place) return this.searchBus(ai.place, user)
      this.startBusSearch(user)
    },
    /** 노선 + 정류장 → 도착 카드 */
    pickArrival(route, stop) {
      return this.fetchTurn(`${busNo(route.number)} · ${stop.name}`, () => arrivalTurn(route, stop))
    },
    /** AI 가 노선 번호와 정류장 이름을 같이 뽑았을 때 ("조리미입구인데 1004번 광역버스 언제 와"): 검색 대신
     *  그 이름의 정류장(DB, 방면 포함)을 지나는, 번호가 정확히 같은 노선만 고른다. express = 문장에 "광역"이 있으면 광역만.
     *  버스·정류장 조회 카드에서도 쓴다 (routeId·stop = 자동완성에서 고른 노선·정류장).
     *  한 쌍이면 바로 도착 카드, 여럿이면 방면 고르기(busAt), 없으면 못 찾았다는 안내와 함께 번호 결과 목록 */
    findBusAt(number, place, user, { express = false, routeId = null, stop = null } = {}) {
      return this.fetchTurn(user, async () => {
        let stops = [stop] // stop·routeId = 카드에서 고른 정류장·노선
        if (!stop) {
          const found = await searchStops(place)
          const same = found.filter((s) => s.name === place) // 이름이 같은 정류장은 모두 본다 ("구로구청" 7곳 중 방면별로 서는 곳이 다름)
          stops = same.length ? same : found.slice(0, MAX_RESULTS)
        }
        const details = await Promise.all(stops.map((s) => getStop(s.stopId, true)))
        const pairsBy = (same) => details.flatMap((d) => (d.routes || []).filter((r) => same(r) && (!routeId || r.routeId === routeId)).map((route) => ({ route, stop: d })))
        let pairs = pairsBy((r) => r.number === number)
        // 번호가 정확히 같은 노선이 없으면 앞 영문자·괄호만 다른 번호도 ("9501" → "P9501(출근)")
        if (!pairs.length) pairs = pairsBy((r) => coreNo(r.number) === number)
        if (express && pairs.some((p) => isExpress(p.route))) pairs = pairs.filter((p) => isExpress(p.route))
        if (pairs.length === 1) return arrivalTurn(pairs[0].route, pairs[0].stop)
        if (pairs.length) return { screen: 'busAt', number, place, pairs }
        return { screen: 'busResults', ...(await busLookup(number, { routeOnly: true, express })), missedAt: { number, place } }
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
    /** 경로 찾기 시작: 출발지·도착지를 한 카드에서 같이 입력 (칸마다 자동완성, 출발지는 내 위치도).
     *  oq·dq = AI 가 뽑은 이름을 미리 채움 → 그 이름으로 후보를 찾아 1개뿐이면 바로 고른 것으로.
     *  origin·dest = 고른 장소 (자동완성에서 골라야 [경로 찾기]), sugg = 칸별 후보 ([] 없음 · null 못 찾음), poi = 칸별 [장소로 찾기]를 눌렀는지 */
    async startRoute(user, oq = '', dq = '') {
      this.go(user, 'routeInput', { oq, dq, useMe: false, origin: null, dest: null, sugg: { origin: [], dest: [] }, poi: { origin: false, dest: false } })
      const t = this.log[this.log.length - 1]
      await Promise.all([['origin', oq], ['dest', dq]].filter(([, q]) => q.trim()).map(async ([side, q]) => {
        const items = await this.suggest(t, side, q)
        if (items.length === 1) this.pickSuggestion(t, side, items[0])
      }))
    },
    /** 출발·도착 칸 자동완성: placesOf (역·정류장 DB 전용). 그새 칸의 글자가 바뀌었으면 버린다 */
    async suggest(turn, side, q) {
      let items = []
      try {
        items = (await placesOf(q.trim())).items
      } catch (e) {
        items = []
      }
      if (turn[side === 'origin' ? 'oq' : 'dq'] !== q) return []
      turn.sugg[side] = items.length ? items : null
      return items
    },
    /** 자동완성에서 고르기: 칸에 이름을 넣고 후보 목록을 닫는다 */
    /** [장소로 찾기]: 칸의 글자로 장소 검색 1회 → 후보를 장소로 바꾼다. 그새 글자가 바뀌었으면 버린다 */
    async searchPlaces(turn, side) {
      const q = turn[side === 'origin' ? 'oq' : 'dq']
      if (!q.trim()) return
      turn.poi[side] = true
      let items = []
      try {
        items = await poisOf(q.trim())
      } catch (e) {
        items = []
      }
      if (turn[side === 'origin' ? 'oq' : 'dq'] !== q) return
      turn.sugg[side] = items.length ? items : null
    },
    pickSuggestion(turn, side, item) {
      turn[side] = item
      turn[side === 'origin' ? 'oq' : 'dq'] = item.name
      turn.sugg[side] = []
    },
    /** 경로 찾기 (POST /transit/routes 1회, 길찾기 화면과 같은 API) → 챗봇 안에서만 요약.
     *  좌측 길찾기(search 스토어)는 건드리지 않고, 결과는 턴(handoff)에 두었다가 [경로 검색] 때만 넘긴다 */
    findRoute(origin, dest) {
      return this.fetchTurn(`${origin.name} → ${dest.name}`, async () => {
        if (origin.type !== 'ME' && origin.p.name === dest.p.name) throw new Error('출발지와 도착지가 같아요')
        let start = origin.p
        if (origin.type === 'ME') {
          const pos = await useGeolocation().locate()
          if (pos.fallback) throw new Error('현재 위치를 가져오지 못했어요')
          start = { ...MY_LOCATION, lat: pos.lat, lng: pos.lng }
        }
        const res = await findTransitRoutes({
          start: { lat: start.lat, lng: start.lng, name: start.name },
          end: { lat: dest.p.lat, lng: dest.p.lng, name: dest.p.name },
        })
        const list = res.itineraries || []
        return {
          screen: 'routeSummary',
          from: origin.name,
          to: dest.name,
          total: list.length,
          items: list.map((it) => ({ totalMin: it.totalMin, steps: (it.legs || []).filter((l) => l.mode !== 'WALK').map(legLabel) })),
          shown: MAX_SUMMARY, // 처음엔 3개, [더보기]로 나머지 (받아 둔 결과라 API 다시 안 부름)
          handoff: { origin: start, dest: dest.p, res },
        }
      })
    },
    /** [경로 검색]: 받아 둔 출발·도착·경로 결과를 좌측 길찾기(search 스토어)에 넣는다 (경로 API 다시 안 부름).
     *  setOrigin·setDest + search.findRoutes() 가 결과를 넣는 것과 같은 칸만 바꾼다 (팀 search 스토어 코드는 그대로).
     *  객체 $patch 는 칸끼리 섞으므로 함수 $patch 로 통째로 바꾸고, 챗봇 턴과 같은 객체를 쓰지 않게 복사한다 */
    showInDirections(turn) {
      const { origin, dest, res } = turn.handoff
      const itineraries = [...(res.itineraries || [])]
      useSearchStore().$patch((s) => {
        s.origin = { ...origin }
        s.dest = { ...dest }
        s.itineraries = itineraries
        s.transitIncidents = [...(res.incidents || [])]
        s.transitSource = res.source || ''
        s.selectedItinerary = itineraries[0] || null
        s.selectedIndex = 0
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
