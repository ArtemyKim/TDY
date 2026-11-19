// UI 스토어 — 드로어 열림 상태, 지도 핀/연하게 토글, 메인 시트 펼침, 서버 공개 설정(/config/public: TMAP 키·메신저 반경), 서버 상태(/health) (NFR-02, NFR-03)
import { defineStore } from 'pinia'
import { getPublicConfig, getHealth } from '@/api/config'

export const useUiStore = defineStore('ui', {
  state: () => ({
    drawerOpen: false,
    // 서버가 꺼져 있을 때를 대비한 기본값. chatRadiusM 은 API.md 기준 100m
    config: { tmapAppKey: '', chatRadiusM: 100, chatTtlHours: 24 },
    configLoaded: false,
    health: null, // { status, dataSource, push, transit, ... }
    // 지도에 정류장 핀 표시 여부 — 내 위치 버튼 아래 토글. 브라우저에 기억
    showStops: (() => { try { return localStorage.getItem('tdy.showStops') !== '0' } catch (e) { return true } })(),
    // 지도에 정류장 근처 화장실 표시 여부 — 기본은 꺼짐(정류장 핀과 겹쳐 복잡해지지 않게). 브라우저에 기억
    showToilets: (() => { try { return localStorage.getItem('tdy.showToilets') === '1' } catch (e) { return false } })(),
    // 지도 타일 연하게 (라벨은 타일에 구워져 있어 숨길 수 없으므로 채도만 낮춘다). 브라우저에 기억
    dimMap: (() => { try { return localStorage.getItem('tdy.dimMap') === '1' } catch (e) { return false } })(),
    /** 지도 메인에 "항상 표시" 루틴 경로와 스케줄러 일정 경로를 그릴지 (전체 on/off, 브라우저에 기억) */
    showRoutines: (() => { try { return localStorage.getItem('tdy.showRoutines') !== '0' } catch (e) { return true } })(),
    /** 지도에 이례상황(마커·범위)을 그릴지. 브라우저에 기억 */
    showIncidents: (() => { try { return localStorage.getItem('tdy.showIncidents') !== '0' } catch (e) { return true } })(),
    /** 지도 이례상황을 종류별 색(집회·시위/행사·통제/사고/공사)으로 구분해 그릴지. 끄면 전부 빨강. 브라우저에 기억 */
    incidentColors: (() => { try { return localStorage.getItem('tdy.incidentColors') === '1' } catch (e) { return false } })(),
    /**
     * 지도 이례상황 시간대 필터 (utils/incidents INCIDENT_TIMES 의 key). 'all' = 전체.
     * 브라우저에 기억하지 않는다 — 화면을 새로 열면 항상 '전체'. 예전에는 기억했는데, "지금 진행 중"·"오전" 으로 둔 채 잊으면
     * 다음 날에도 오후 집회(SPATIC)가 전부 숨겨져 "집회가 안 뜬다" 로 보였다. 예전에 저장된 값은 지운다.
     */
    incidentTime: (() => { try { localStorage.removeItem('tdy.incidentTime') } catch (e) { /* ignore */ } return 'all' })(),
    /** 이례상황 설정 패널(표시 on/off · 종류별 색 · 시간대) 열림 (세션 동안만) */
    incidentTimeOpen: false,
    // 지도 메인 하단 시트 펼침 여부 (세션 동안만 유지, 저장 안 함)
    sheetExpanded: false,
    /** 로그아웃 확인 창 열림 (LogoutConfirm.vue) */
    logoutConfirmOpen: false,
  }),
  actions: {
    openDrawer() {
      this.drawerOpen = true
    },
    /** 로그아웃 버튼을 눌렀을 때: 바로 로그아웃하지 않고 확인 창을 띄운다 */
    askLogout() {
      this.logoutConfirmOpen = true
    },
    toggleStops() {
      this.showStops = !this.showStops
      try { localStorage.setItem('tdy.showStops', this.showStops ? '1' : '0') } catch (e) { /* ignore */ }
    },
    toggleToilets() {
      this.showToilets = !this.showToilets
      try { localStorage.setItem('tdy.showToilets', this.showToilets ? '1' : '0') } catch (e) { /* ignore */ }
    },
    toggleRoutines() {
      this.showRoutines = !this.showRoutines
      try { localStorage.setItem('tdy.showRoutines', this.showRoutines ? '1' : '0') } catch (e) { /* ignore */ }
    },
    toggleDimMap() {
      this.dimMap = !this.dimMap
      try { localStorage.setItem('tdy.dimMap', this.dimMap ? '1' : '0') } catch (e) { /* ignore */ }
    },
    toggleIncidents() {
      this.showIncidents = !this.showIncidents
      try { localStorage.setItem('tdy.showIncidents', this.showIncidents ? '1' : '0') } catch (e) { /* ignore */ }
    },
    toggleIncidentColors() {
      this.incidentColors = !this.incidentColors
      try { localStorage.setItem('tdy.incidentColors', this.incidentColors ? '1' : '0') } catch (e) { /* ignore */ }
    },
    setIncidentTime(key) {
      this.incidentTime = key || 'all' // 이 화면을 닫을 때까지만 유지 (저장하지 않음)
    },
    toggleIncidentTimeOpen() {
      this.incidentTimeOpen = !this.incidentTimeOpen
    },
    setSheetExpanded(v) {
      this.sheetExpanded = !!v
    },
    closeDrawer() {
      this.drawerOpen = false
    },
    async loadPublicConfig() {
      try {
        const c = await getPublicConfig()
        this.config = { ...this.config, ...c }
      } catch (e) {
        /* 서버 미기동: 기본값 유지 */
      } finally {
        this.configLoaded = true
      }
    },
    async loadHealth() {
      try {
        this.health = await getHealth()
      } catch (e) {
        this.health = null
      }
    },
  },
})
