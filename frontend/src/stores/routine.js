// 루틴 스토어 — 내 루틴 목록, 저장/수정/삭제/on-off, 오늘 상태 캐시 (FR-06, FR-07)
import { defineStore } from 'pinia'
import * as routineApi from '@/api/routine'
import { useMapStore } from '@/stores/map'

/** 경로 스냅샷의 BUS 구간에서 "탈 수 있는 노선" — 구간별로 고른 노선, 없으면 매칭된 노선 전부 */
export function usableRoutes(it, legIdx) {
  const leg = it?.itinerary?.legs?.[legIdx]
  if (!leg || leg.mode !== 'BUS') return []
  const matched = (leg.routes || []).filter((r) => r.routeId)
  const chosen = it.selectedRouteIds?.[String(legIdx)] || []
  const picked = matched.filter((r) => chosen.includes(String(r.routeId)))
  return picked.length ? picked : matched
}
/** 루틴의 모든 경로·버스 구간의 노선 ID (문자열, 중복 제거) */
export function routineRouteIds(r) {
  const out = []
  for (const it of r?.itineraries || []) {
    ;(it.itinerary?.legs || []).forEach((l, i) => {
      if (l.mode !== 'BUS') return
      for (const x of usableRoutes(it, i)) if (!out.includes(String(x.routeId))) out.push(String(x.routeId))
    })
  }
  return out
}
/** 이 노선을 쓰는 루틴의 경로 (지도 메인에서 그릴 것). 없으면 null */
export function itineraryUsing(list, routeId) {
  for (const r of list || []) {
    for (const it of r.itineraries || []) if (routineRouteIds({ itineraries: [it] }).includes(String(routeId))) return { routine: r, it }
  }
  return null
}

export const useRoutineStore = defineStore('routine', {
  state: () => ({
    list: [], // Routine[]
    loaded: false,
    loading: false,
    status: {}, // routineId → RoutineStatus (알림 화면 폴링 결과)
  }),
  getters: {
    /** 내 루틴의 경로에 들어 있는(사용자가 고른) 버스 노선 ID 집합 (지도 메인 대표 노선 선택용) */
    routeIds: (s) => new Set(s.list.flatMap((r) => routineRouteIds(r))),
    enabledFirst: (s) => s.list.find((r) => r.enabled) || s.list[0] || null,
    /** 지도에 항상 표시할 루틴 */
    shownOnMap: (s) => s.list.filter((r) => r.showOnMap !== false),
  },
  actions: {
    async load() {
      this.loading = true
      try {
        this.list = await routineApi.listRoutines()
        this.loaded = true
      } finally {
        this.loading = false
      }
    },
    byId(id) {
      return this.list.find((r) => String(r.id) === String(id)) || null
    },
    async save(id, input) {
      const saved = id ? await routineApi.updateRoutine(id, input) : await routineApi.createRoutine(input)
      await this.load()
      return saved
    },
    async remove(id) {
      await routineApi.deleteRoutine(id)
      this.list = this.list.filter((r) => String(r.id) !== String(id))
      // 지운 루틴의 노선을 지도 대표 노선으로 골라 두었다면 해제 — 안 그러면 지도에 그 노선 경로가 남는다
      const map = useMapStore()
      if (map.mapRouteOverride && !this.routeIds.has(String(map.mapRouteOverride))) map.mapRouteOverride = null
    },
    async setShowOnMap(id, on) {
      const updated = await routineApi.setShowOnMap(id, on)
      this.list = this.list.map((r) => (String(r.id) === String(id) ? updated : r))
      // 숨긴 루틴의 노선이 지도 대표 노선으로 고정(override)돼 있으면 풀어 준다 — 숨겼는데 그 노선이 계속 그려지지 않게
      if (!on) {
        const map = useMapStore()
        const shownIds = new Set(this.shownOnMap.flatMap((r) => routineRouteIds(r)))
        if (map.mapRouteOverride && !shownIds.has(String(map.mapRouteOverride))) map.mapRouteOverride = null
      }
      return updated
    },
    /** 전체 켜기/끄기 (내 루틴 화면) — 루틴마다 PATCH */
    async setShowOnMapAll(on) {
      for (const r of this.list) if (!!r.showOnMap !== on) await this.setShowOnMap(r.id, on)
    },
    async toggle(id, enabled) {
      const updated = await routineApi.setEnabled(id, enabled)
      this.list = this.list.map((r) => (String(r.id) === String(id) ? updated : r))
      return updated
    },
    async fetchStatus(id) {
      const st = await routineApi.getStatus(id)
      this.status[String(id)] = st
      return st
    },
    clear() {
      this.list = []
      this.loaded = false
      this.status = {}
    },
  },
})
