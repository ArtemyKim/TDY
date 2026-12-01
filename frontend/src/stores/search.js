// 검색 스토어 — 출발/도착지, 최근 검색(로그인: 서버 / 비회원: localStorage 10건), 경로 결과, 놓친 버스 안내 (FR-02, FR-10)
import { defineStore } from 'pinia'
import * as recentApi from '@/api/recent'
import * as transitApi from '@/api/transit'
import { useAuthStore } from '@/stores/auth'

const LOCAL_KEY = 'tdy.recent'
const MAX_LOCAL = 10

/** 출발지 기본값: 내 위치(GPS). lat/lng 는 경로 찾기 시점에 GPS 로 채운다 */
export const MY_LOCATION = { name: '내 위치 (GPS)', type: 'ME', lat: null, lng: null }

function readLocal() {
  try {
    const v = JSON.parse(localStorage.getItem(LOCAL_KEY) || '[]')
    return Array.isArray(v) ? v : []
  } catch (e) {
    return []
  }
}
function writeLocal(list) {
  try {
    localStorage.setItem(LOCAL_KEY, JSON.stringify(list.slice(0, MAX_LOCAL)))
  } catch (e) {
    /* ignore */
  }
}

export const useSearchStore = defineStore('search', {
  state: () => ({
    query: '',
    picking: null, // null | 'origin' | 'dest' — 출발/도착 선택 모드
    origin: { ...MY_LOCATION }, // { name, lat, lng, type:'ME'|'STOP'|'STATION'|'PLACE'|'PIN' }
    dest: null,
    recent: [], // RecentSearch[]
    // 경로 결과 (TransitRoutesView)
    itineraries: [],
    transitIncidents: [], // IncidentImpact[]
    transitSource: '',
    transitLoading: false,
    selectedItinerary: null, // 경로 지도에 그릴 경로
    selectedIndex: 0, // itineraries 안에서 선택한 경로 index (/transit/map/:index)
    missed: null, // { bus, to, name } 놓친 버스 안내 카드
  }),
  getters: {
    hasDest: (s) => !!s.dest,
  },
  actions: {
    setOrigin(p) {
      this.origin = p || { ...MY_LOCATION }
    },
    setDest(p) {
      this.dest = p
    },
    swap() {
      const o = this.origin
      this.origin = this.dest
      this.dest = o
    },
    resetPlaces() {
      this.origin = { ...MY_LOCATION }
      this.dest = null
    },
    /** 최근 검색 불러오기 — 로그인이면 서버, 아니면 localStorage */
    async loadRecent() {
      const auth = useAuthStore()
      if (auth.isLoggedIn) {
        try {
          this.recent = await recentApi.listRecent()
          return
        } catch (e) {
          /* 서버 실패 시 로컬로 */
        }
      }
      this.recent = readLocal()
    },
    /** 최근 검색 추가. body = { targetType, targetId?, name, sub?, lat?, lng? } */
    async addRecent(body) {
      const auth = useAuthStore()
      if (auth.isLoggedIn) {
        try {
          await recentApi.addRecent(body)
          await this.loadRecent()
          return
        } catch (e) {
          /* 실패 시 로컬 */
        }
      }
      // 같은 대상은 하나만 남기고 맨 앞으로
      const key = (r) => `${r.targetType}:${r.targetId ?? r.name}`
      const list = readLocal().filter((r) => key(r) !== key(body))
      list.unshift({ ...body, id: `local-${Date.now()}`, searchedAt: new Date().toISOString() })
      writeLocal(list)
      this.recent = readLocal()
    },
    async removeRecent(item) {
      const auth = useAuthStore()
      if (auth.isLoggedIn && !String(item.id).startsWith('local-')) {
        try {
          await recentApi.deleteRecent(item.id)
        } catch (e) {
          /* ignore */
        }
        await this.loadRecent()
        return
      }
      writeLocal(readLocal().filter((r) => r.id !== item.id))
      this.recent = readLocal()
    },
    async clearRecent() {
      const auth = useAuthStore()
      if (auth.isLoggedIn) {
        try {
          await recentApi.clearRecent()
        } catch (e) {
          /* ignore */
        }
      }
      writeLocal([])
      this.recent = []
    },
    /** 경로 찾기: origin/dest 는 lat/lng 가 채워져 있어야 한다 */
    async findRoutes() {
      if (!this.origin || !this.dest) return []
      this.transitLoading = true
      try {
        const res = await transitApi.findTransitRoutes({
          start: { lat: this.origin.lat, lng: this.origin.lng, name: this.origin.name },
          end: { lat: this.dest.lat, lng: this.dest.lng, name: this.dest.name },
        })
        // delays(경로 id → 이례상황으로 더 걸리는 분)를 경로마다 delayMin 으로 붙여 둔다 (카드의 "20분 + 10분")
        this.itineraries = (res.itineraries || []).map((it) => ({ ...it, delayMin: res.delays?.[it.id] || 0 }))
        this.transitIncidents = res.incidents || []
        this.transitSource = res.source || ''
        this.selectedItinerary = this.itineraries[0] || null
        this.selectedIndex = 0
        return this.itineraries
      } finally {
        this.transitLoading = false
      }
    },
    /** 탑승 실패(MISSED) 대안 경로를 그대로 결과로 보여줄 때 */
    setAlternative(itinerary, missed) {
      this.itineraries = itinerary ? [itinerary] : []
      this.transitIncidents = []
      this.selectedItinerary = itinerary || null
      this.selectedIndex = 0
      this.missed = missed || null
    },
    /** 경로 카드의 "지도에서 보기" — index 의 경로를 선택 (없으면 false) */
    selectItinerary(index) {
      const i = Number(index)
      const it = this.itineraries[i]
      if (!it) return false
      this.selectedIndex = i
      this.selectedItinerary = it
      return true
    },
    clearMissed() {
      this.missed = null
    },
  },
})
