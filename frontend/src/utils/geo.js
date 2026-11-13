// 좌표 유틸 — 거리 계산(Haversine), 기본 좌표, 좌표 포맷 (FR-01, 지침 4 반경 50m 검증 보조)

/** 서울시청 — 위치 권한이 없을 때 기본 중심 */
export const DEFAULT_CENTER = { lat: 37.5665, lng: 126.978 }

/** 두 좌표 간 거리(m) */
export function distanceM(a, b) {
  if (!a || !b) return Infinity
  const R = 6371000
  const toRad = (x) => (x * Math.PI) / 180
  const dLat = toRad(b.lat - a.lat)
  const dLng = toRad(b.lng - a.lng)
  const s =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2
  return 2 * R * Math.asin(Math.sqrt(s))
}

/** 120 → "120m", 1500 → "1.5km" */
export function distanceText(m) {
  if (m == null || !Number.isFinite(m)) return ''
  if (m < 1000) return `${Math.round(m)}m`
  return `${(m / 1000).toFixed(1)}km`
}

/** 좌표 → "37.5665, 126.9780" */
export function latLngText(p) {
  if (!p) return ''
  return `${Number(p.lat).toFixed(4)}, ${Number(p.lng).toFixed(4)}`
}

/** 쿼리스트링 값(문자열)을 숫자 좌표로 */
export function parseLatLng(lat, lng) {
  const a = Number(lat)
  const b = Number(lng)
  if (!Number.isFinite(a) || !Number.isFinite(b)) return null
  return { lat: a, lng: b }
}
