// 지도 스토어 — 중심·내 위치·주변 정류장/역/이례상황·선택 정류장(+상세 캐시)·대표 노선 override, 검색에서 돌아올 focus (FR-01, FR-11)
import { defineStore } from 'pinia'
import * as stopApi from '@/api/stop'
import * as incidentApi from '@/api/incident'
import { DEFAULT_CENTER, distanceM } from '@/utils/geo'
import { todayISO } from '@/utils/time'
import { stopTypeChips } from '@/utils/format'

export const useMapStore = defineStore('map', {
  state: () => ({
    center: { ...DEFAULT_CENTER },
    me: null, // { lat, lng, accuracy } GPS
    stops: [], // Stop[] 거리순
    incidents: [], // Incident[] 반경 5km
    selectedStopId: null,
    selectedStop: null, // 선택 정류장 객체 (정류장 상세·노선 상세의 탑승 정류장 기본값)
    selectedByUser: false, // 선택 정류장을 사용자가 직접 골랐는지 (자동으로 잡힌 가장 가까운 정류장이면 false) — 직접 고른 정류장은 정류장 표시를 꺼도 지도에 그린다
    selectedDetail: null, // GET /stops/{id} 결과 (routes[].type 으로 시트 헤더의 유형 칩을 만든다)
    mapRouteOverride: null, // 시트의 "내 루틴 노선" 칩으로 고른 노선 (routeId)
    focus: null, // 검색에서 돌아올 때 지도 중심으로 쓸 { lat, lng, stopId? }
    incidentRequest: null, // 패널(내 루틴)에서 "이 이례상황을 지도에서 보기" 요청 (incidentId) — 지도 메인이 처리하고 비운다
    panRequest: null, // 패널에서 "지도를 이 지점으로 부드럽게 옮기기" 요청 { lat, lng } (줌 유지) — 지도 메인이 처리하고 비운다
    routeBuses: null, // 패널에 노선 상세가 열려 있는 동안 그 노선의 실시간 버스 (number·color·typeGroup 포함). 열려 있지 않으면 null
    loading: false,
    lastLoadedAt: null,
  }),
  getters: {
    selected: (s) => s.selectedStop || s.stops.find((x) => String(x.stopId) === String(s.selectedStopId)) || null,
    /** 선택 정류장을 지나는 노선 유형 칩 (상세 로드 전엔 빈 배열) */
    selectedTypeChips: (s) => stopTypeChips(s.selectedDetail?.routes || []),
  },
  actions: {
    setMe(p) {
      this.me = p
    },
    setCenter(c) {
      this.center = { lat: c.lat, lng: c.lng }
    },
    setFocus(f) {
      this.focus = f
    },
    showIncident(id) {
      this.incidentRequest = id
    },
    panTo(p) {
      this.panRequest = { lat: p.lat, lng: p.lng }
    },
    setRouteBuses(list) {
      this.routeBuses = list
    },
    selectStop(stop, byUser = true) {
      this.selectedStopId = stop ? stop.stopId : null
      this.selectedStop = stop || null
      this.selectedByUser = !!stop && byUser
      this.mapRouteOverride = null
      this.loadSelectedDetail()
    },
    /** 선택 정류장 상세(노선 목록)를 받아 캐시. 늦게 온 응답이 다른 정류장 것이면 버린다 */
    async loadSelectedDetail() {
      const id = this.selectedStopId
      if (id == null) {
        this.selectedDetail = null
        return
      }
      if (this.selectedDetail && String(this.selectedDetail.stopId) === String(id)) return
      // 상세 객체(routes 포함)가 이미 넘어온 경우 그대로 사용
      if (this.selectedStop && Array.isArray(this.selectedStop.routes)) {
        this.selectedDetail = this.selectedStop
        return
      }
      this.selectedDetail = null
      try {
        const d = await stopApi.getStop(id)
        if (String(this.selectedStopId) === String(id)) this.selectedDetail = d
      } catch (e) {
        /* 상세 실패 시 칩만 비워 둔다 */
      }
    },
    /**
     * 이례상황만 다시 받기 (지도 메인이 1분마다 + 앱으로 돌아올 때 호출).
     * 서버는 TOPIS 돌발이 해제되면(목록에서 사라지면) 5분 안에 종료 처리하므로, 그 변화를 지도를 안 움직여도 반영한다.
     */
    async refreshIncidents(lat, lng) {
      try {
        const list = await incidentApi.listIncidents({ date: todayISO(), lat, lng, radius: 20000, active: true })
        if (Array.isArray(list)) this.incidents = list
      } catch (e) {
        /* 실패하면 기존 목록 유지 */
      }
    },
    /** 좌표 주변 정류장·이례상황을 한 번에 불러온다 (실패해도 각각 독립) */
    async loadAround(lat, lng, { radius = 500, selectNearest = false } = {}) {
      this.loading = true
      const [stops, incidents] = await Promise.all([
        stopApi.nearbyStops(lat, lng, radius).catch(() => []),
        incidentApi.listIncidents({ date: todayISO(), lat, lng, radius: 20000, active: true }).catch(() => null), // 반경 20km: 서울 전역이 보이도록. active: 이미 끝난 것 제외
      ])
      this.stops = Array.isArray(stops) ? stops : []
      if (Array.isArray(incidents)) this.incidents = incidents // 실패(null)면 기존 목록 유지 — 잠깐 끊겼다고 지도에서 다 사라지지 않게
      this.loading = false
      this.lastLoadedAt = Date.now()
      // 거리순 응답이므로 첫 번째가 가장 가까운 정류장. 혹시 모를 순서 오류 대비 직접 계산
      if (selectNearest && this.stops.length) {
        const here = { lat, lng }
        const nearest = [...this.stops].sort((a, b) => distanceM(here, a) - distanceM(here, b))[0]
        this.selectStop(nearest, false)
      }
      return this.stops
    },
  },
})
