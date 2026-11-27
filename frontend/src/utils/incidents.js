// 이례상황 공통 — 종류별 색/묶음, 경로(Itinerary)별 영향 판정 (FR-11)

/**
 * 종류 묶음 (너무 세분하지 않는다): 집회·시위 / 행사·통제 / 사고 / 공사
 * 서버 kind: PROTEST | EVENT | CONTROL | ACCIDENT | CONSTRUCTION
 */
export const INCIDENT_GROUPS = [
  { key: 'protest', label: '집회·시위', color: '#C8464E', kinds: ['PROTEST'] },
  { key: 'event', label: '행사·통제', color: '#E8892B', kinds: ['EVENT', 'CONTROL'] },
  { key: 'accident', label: '사고', color: '#7B4FBF', kinds: ['ACCIDENT'] },
  { key: 'construction', label: '공사', color: '#5A6B86', kinds: ['CONSTRUCTION'] },
  // 서울시 실시간 도시데이터 "붐빔" — 승차 혼잡 안내. 색은 토큰 --route-green (예전 노랑 #D99A1E 은 행사·통제 주황과 헷갈렸다)
  { key: 'crowd', label: '인파', color: '#3CB44B', kinds: ['CROWD'] },
]
export const DEFAULT_INCIDENT_COLOR = '#C8464E'

export function incidentGroup(kind) {
  return INCIDENT_GROUPS.find((g) => g.kinds.includes(kind)) || INCIDENT_GROUPS[0]
}
/** 종류별 색. byKind 가 false 면 모두 기본(빨강) */
export function incidentColor(kind, byKind = true) {
  return byKind ? incidentGroup(kind).color : DEFAULT_INCIDENT_COLOR
}

/**
 * 경로 하나가 이례상황 영향을 받는지: 경로의 버스 구간(routeId, 승차~하차 순번)과 IncidentImpact(routeId, fromStop.seq~toStop.seq)가 겹치면.
 * 서버 TransitService.onMySegments / RoutineService.incidentsOf 와 같은 기준. 순번을 모르면 보수적으로 포함.
 * @returns IncidentImpact[] (incidentId 기준 중복 제거)
 */
export function impactsForItinerary(itinerary, impacts) {
  if (!itinerary?.legs?.length || !impacts?.length) return []
  const out = []
  const seen = new Set()
  for (const imp of impacts) {
    if (imp.routeId == null) continue
    let hit = false
    for (const leg of itinerary.legs) {
      for (const lr of leg.routes || []) {
        if (String(lr.routeId) !== String(imp.routeId)) continue
        if (lr.fromSeq == null || lr.toSeq == null) { hit = true; continue }
        const f = imp.fromStop?.seq, t = imp.toStop?.seq
        if (f == null || t == null) { hit = true; continue }
        const lo = Math.min(lr.fromSeq, lr.toSeq), hi = Math.max(lr.fromSeq, lr.toSeq)
        if (f <= hi && t >= lo) hit = true
      }
    }
    if (hit && !seen.has(String(imp.incidentId))) {
      seen.add(String(imp.incidentId))
      out.push(imp)
    }
  }
  return out
}

/**
 * 지도에는 **지금 진행 중인 것만** 그린다 — 시작했고 아직 안 끝난 것.
 * 시작 시각을 모르면 이미 시작한 것으로, 종료 시각을 모르면 "계속"으로 본다.
 * (예정·종료된 이례상황은 지도를 어지럽히기만 해서 시간대 필터 대신 이 규칙 하나로 바꿨다)
 * @param inc   Incident (startsAt/endsAt ISO)
 * @param nowMs 기준 시각
 */
export function isOngoing(inc, nowMs = Date.now()) {
  const s = inc.startsAt ? new Date(inc.startsAt).getTime() : NaN
  const e = inc.endsAt ? new Date(inc.endsAt).getTime() : NaN
  return (Number.isNaN(s) || s <= nowMs) && (Number.isNaN(e) || e > nowMs)
}
