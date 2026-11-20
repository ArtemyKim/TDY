// 표시 포맷 유틸 — 노선 배지 색, 좌석 상태, 혼잡도 색, 도착 문구, 거리→도보 분 (FR-04, FR-05, DESIGN.md §2)

/** API Route/Arrival → 배지 색 클래스 (red|green|blue|yellow). DESIGN.md §2 규칙 */
export function routeClass(r) {
  if (!r) return 'blue'
  const type = String(r.type || '')
  // typeGroup 이 없고 type 글자만 있는 경우(최근 검색 기록 등)도 광역으로 본다 — Route.java 의 EXPRESS 판정과 같은 낱말
  if (r.typeGroup === 'EXPRESS' || r.isExpress || /광역|공항|시외|직행/.test(type)) return 'red'
  if (/순환|따복/.test(type)) return 'yellow'
  if (/간선|심야/.test(type)) return 'blue'
  if (/지선|일반|마을|농어촌/.test(type)) return 'green'
  return 'blue'
}

/** 배지 색 클래스 → 실제 색 (지도 폴리라인·버스 마커용) */
export const ROUTE_COLORS = { red: '#E8352B', green: '#3CB44B', blue: '#3D5BAB', yellow: '#F2B705' }
export function routeColor(r) {
  return ROUTE_COLORS[routeClass(r)]
}

/** typeGroup → "광역버스"|"일반버스" (프로토타입 TYPE_LABEL) */
export function typeLabel(r) {
  if (!r) return ''
  return r.typeGroup === 'EXPRESS' || r.isExpress ? '광역버스' : '일반버스'
}

/** region 코드 → 표시 이름 */
export function regionLabel(region) {
  return region === 'SEOUL' ? '서울' : region === 'GG' ? '경기' : region || ''
}

/**
 * 예측 좌석 → [라벨, 배경색, 점 색] (DESIGN.md §2 좌석 상태). null 이면 null
 * ≤3 만석 임박 / ≤10 여유 적음 / 그 외 여유 있음
 */
export function seatStatus(p) {
  if (p === null || p === undefined) return null
  if (p <= 3) return ['만석 임박', '#FCD1D1', '#10294E']
  if (p <= 10) return ['여유 적음', '#FFDEB3', '#FFBE87']
  return ['여유 있음', '#C0D4B6', '#7A8771']
}

/** 혼잡도 문자열 → [배경색, 점 색] (프로토타입 crowdStyle) */
export function crowdStyle(c) {
  if (c === '여유') return ['#C0D4B6', '#7A8771']
  if (c === '혼잡') return ['#FCD1D1', '#10294E']
  return ['#FFDEB3', '#FFBE87']
}

/** arrivalSec → "3분" / "곧 도착" (API.md §3 표시 규칙) */
export function etaText(sec) {
  if (sec === null || sec === undefined) return '정보 없음'
  if (sec < 60) return '곧 도착'
  return `${Math.round(sec / 60)}분`
}

/** nextArrivalSec → "다음 14분" (없으면 빈 문자열) */
export function nextText(sec) {
  if (sec === null || sec === undefined) return ''
  return `다음 ${Math.max(1, Math.round(sec / 60))}분`
}

/** Arrival → "2정거장 전 · 장릉입구" (정보 없으면 "출발 전") */
export function whereText(a) {
  if (!a) return ''
  if (a.stopsBefore === null || a.stopsBefore === undefined) return '출발 전'
  return `${a.stopsBefore}정거장 전${a.whereStopName ? ' · ' + a.whereStopName : ''}`
}

/** Arrival 에 실제 접근 중인 버스가 있는지 (status NO_BUS 또는 arrivalSec 없음 → false) */
export function isArriving(a) {
  return !!a && a.status !== 'NO_BUS' && a.status !== 'DEPOT' && a.arrivalSec !== null && a.arrivalSec !== undefined
}
/** 접근 중인 버스가 없을 때의 짧은 문구 — 도착정보 API 호출이 실패한 것(CALL_FAILED)은 따로 알린다 */
export function noArrivalText(a) {
  return a?.status === 'CALL_FAILED' ? '호출 실패' : '도착 정보 없음'
}
/** 접근 중인 버스가 없는 이유 한 줄 (status · failReason 별) */
export function noArrivalDetail(a) {
  if (a?.status === 'DEPOT') return '차고지 출발 대기 · 이 정류장이 기점이에요'
  if (a?.status === 'CALL_FAILED') {
    const why = { QUOTA_EXCEEDED: '오늘 호출 한도를 넘었어요', KEY_NOT_REGISTERED: '등록되지 않은 인증키예요' }[a.failReason] || '공공데이터 서버가 응답하지 않아요'
    return `도착 정보 호출 실패 · ${why}`
  }
  if (a?.status === 'NO_INFO') return '도착 정보 없음 · 공공데이터 응답에 이 노선이 없어요'
  return '접근 중인 버스 없음 · 운행 전이거나 종료됐을 수 있어요'
}
/** Arrival[] 중 접근 중인 버스만 (NO_BUS 행 제외) */
export function arrivingOnly(list = []) {
  return (list || []).filter(isArriving)
}

/** 정류장을 지나는 노선 유형 칩 — 표시 순서 광역/공항/간선/지선/일반/마을/심야/기타 (지도 메인 접힌 시트) */
export const STOP_TYPE_ORDER = ['광역', '공항', '간선', '지선', '일반', '마을', '심야', '기타']
export function stopTypeLabel(type) {
  const t = String(type || '')
  for (const k of STOP_TYPE_ORDER.slice(0, 7)) if (t.includes(k)) return k
  return '기타'
}
/** Route[] → [{ label, color }] 중복 제거·표시 순서. color 는 그 유형 첫 노선의 배지 색 */
export function stopTypeChips(routes = [], max = 6) {
  const seen = new Map()
  for (const r of routes || []) {
    const label = stopTypeLabel(r.type)
    if (!seen.has(label)) seen.set(label, { label, color: routeColor(r), cls: routeClass(r) })
  }
  return STOP_TYPE_ORDER.filter((k) => seen.has(k)).map((k) => seen.get(k)).slice(0, max)
}

/** 거리(m) → 도보 분 (약 70m/분) */
export function walkMin(distM) {
  if (distM === null || distM === undefined) return null
  return Math.max(1, Math.round(distM / 70))
}

/** 요일 코드 ↔ 한글 */
export const DAY_CODES = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN']
export const DAY_LABELS = ['월', '화', '수', '목', '금', '토', '일']
export function daysToFlags(days = []) {
  return DAY_CODES.map((c) => days.includes(c))
}
export function flagsToDays(flags = []) {
  return DAY_CODES.filter((_, i) => flags[i])
}

/** 아이디 규칙: 영문·숫자 4~16자 */
export function idOk(id) {
  return /^[a-zA-Z0-9]{4,16}$/.test(id || '')
}
export function emailOk(e) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test((e || '').trim())
}
