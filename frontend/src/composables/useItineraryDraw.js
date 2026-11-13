// 경로(Itinerary) 지도 그리기 공통 — 구간 좌표 보정, 출발/도착/환승 핀 HTML, 범위 좌표, 구간 문구. TransitMapView·IncidentMapView 가 같이 쓴다 (FR-02, FR-11)
import { icon } from '@/utils/icons'

const esc = (s) => String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]))
const isPt = (p) => p && Number.isFinite(Number(p.lat)) && Number.isFinite(Number(p.lng))

/** 구간 색: 도보 회색, 버스/지하철은 서버가 준 color (없으면 기본값) */
export function legColor(l) {
  if (!l) return '#4472B8'
  if (l.mode === 'WALK') return '#B8C5DA'
  return l.color || (l.mode === 'BUS' ? '#4472B8' : '#00A84D')
}

/** 구간 좌표 배열. points 가 없으면 from/to 좌표(있을 때)로 직선, 그것도 없으면 [] (그 구간은 건너뜀) */
export function legLinePoints(l) {
  if (!l) return []
  if (Array.isArray(l.points) && l.points.filter(isPt).length >= 2) return l.points.filter(isPt)
  // 서버 응답 변형 대비: fromLat/fromLng·toLat/toLng 또는 start/end 객체
  const a = isPt(l.start) ? l.start : isPt({ lat: l.fromLat, lng: l.fromLng }) ? { lat: l.fromLat, lng: l.fromLng } : null
  const b = isPt(l.end) ? l.end : isPt({ lat: l.toLat, lng: l.toLng }) ? { lat: l.toLat, lng: l.toLng } : null
  return a && b ? [a, b] : []
}

/** MapMarkers 의 legs prop 으로 넘길 형태 — points 를 보정해 둔 복사본 (빈 구간은 제외) */
export function drawableLegs(legs = []) {
  return (legs || []).map((l) => ({ ...l, points: legLinePoints(l) })).filter((l) => l.points.length >= 2)
}

/** fitBounds 용 모든 좌표 */
export function itineraryPoints(legs = []) {
  return drawableLegs(legs).flatMap((l) => l.points)
}

/** 작은 점 핀 (출발 navy / 도착 red) — 프로토타입 SVG 점 스타일 */
function dot(bg, label, color) {
  return `<div style="display:flex;align-items:center;gap:4px"><span data-anchor style="width:18px;height:18px;border-radius:50%;background:${bg};border:3px solid #fff;box-shadow:0 2px 6px rgba(16,41,78,.3)"></span><span style="font-size:12px;font-weight:800;color:${color};text-shadow:0 0 3px #fff,0 0 3px #fff">${esc(label)}</span></div>`
}
/** 탑승/하차(환승) 핀 — 구간 색 원 + 버스/지하철 아이콘 */
function rideDot(color, label, mode) {
  const ic = mode === 'SUBWAY' ? `<span style="font-size:11px;font-weight:800;color:#fff">M</span>` : icon('bus', '#fff', 14)
  return `<div style="display:flex;align-items:center;gap:4px"><span data-anchor style="width:30px;height:30px;border-radius:50%;background:${esc(color)};border:3px solid #fff;display:flex;align-items:center;justify-content:center;box-shadow:0 2px 6px rgba(16,41,78,.3)">${ic}</span><span style="font-size:11px;font-weight:800;color:${esc(color)};text-shadow:0 0 3px #fff,0 0 3px #fff">${esc(label)}</span></div>`
}

/**
 * 출발·도착·환승 핀 [{ lat, lng, html }].
 * 출발 = 첫 구간 첫 점, 도착 = 마지막 구간 끝 점, 버스/지하철 구간마다 탑승·하차 점 (환승 지점)
 */
export function itineraryPins(legs = []) {
  const out = []
  const L = drawableLegs(legs)
  if (!L.length) return out
  const first = L[0].points[0]
  const lastLeg = L[L.length - 1]
  const last = lastLeg.points[lastLeg.points.length - 1]
  out.push({ lat: first.lat, lng: first.lng, html: dot('#10294E', '출발', '#10294E') })
  for (const l of L) {
    if (l.mode === 'WALK') continue
    const a = l.points[0]
    const b = l.points[l.points.length - 1]
    const color = legColor(l)
    out.push({ lat: a.lat, lng: a.lng, html: rideDot(color, `${l.number || l.line || ''} 탑승`.trim(), l.mode) })
    out.push({ lat: b.lat, lng: b.lng, html: rideDot(color, '하차', l.mode) })
  }
  out.push({ lat: last.lat, lng: last.lng, html: dot('#C8303C', '도착', '#C8303C') })
  return out
}

/** 끝점 이름: from/to 가 객체({name,...})면 name, 문자열이면 그대로 */
export const endName = (p) => (p && typeof p === 'object' ? p.name || '' : p || '')

/** 출발·도착 핀만 (지도 메인에 "항상 표시" 루틴을 여러 개 그릴 때 — 라벨에 루틴 이름) */
export function itineraryEndPins(legs = [], fromLabel = '출발', toLabel = '도착') {
  const L = drawableLegs(legs)
  if (!L.length) return []
  const first = L[0].points[0]
  const lastLeg = L[L.length - 1]
  const last = lastLeg.points[lastLeg.points.length - 1]
  return [
    { lat: first.lat, lng: first.lng, html: dot('#10294E', fromLabel, '#10294E') },
    { lat: last.lat, lng: last.lng, html: dot('#C8303C', toLabel, '#C8303C') },
  ]
}

/** 구간 한 줄 문구: 버스 "풍무역 → 광화문역7번출구 · 12정류장 · 48분", 지하철 "당산 → 시청 · 18분", 도보 "도보 5분" */
export function legText(l) {
  if (!l) return ''
  if (l.mode === 'WALK') return `도보 ${l.min ?? '-'}분${l.distanceM ? ` · ${l.distanceM}m` : ''}`
  const stops = l.mode === 'BUS' && l.stops ? ` · ${l.stops}정류장` : ''
  return `${endName(l.from)} → ${endName(l.to)}${stops} · ${l.min ?? '-'}분`
}

/** BUS 구간의 대표 노선 (routes[representativeIdx]). 없으면 null */
export function representative(l) {
  if (!l || !Array.isArray(l.routes) || !l.routes.length) return null
  const i = Number.isInteger(l.representativeIdx) && l.representativeIdx >= 0 && l.representativeIdx < l.routes.length ? l.representativeIdx : 0
  return l.routes[i]
}
