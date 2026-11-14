// 스케줄러 스토어 — 날짜·시각이 있는 일정(출발 → 도착 + 선택 경로 스냅샷).
// **계정별로 서버에 저장한다** (API.md §11-1). 예전에는 브라우저 localStorage 에만 두어 로그아웃해도·계정을 바꿔도 같은 목록이 보였다.
// 루틴과 달리 요일 반복이 아니라 "특정 날짜 한 번". 화면(월간 달력 + 설정 행 폼)과 저장 구조는 그대로 두고 저장 위치만 옮겼다.
import { defineStore } from 'pinia'
import * as api from '@/api/schedule'
import { useAuthStore } from '@/stores/auth'

/** 일정 색 후보 (프로토타입 SCOLORS) */
export const SCHEDULE_COLORS = ['#4472B8', '#E8705F', '#E79A2E', '#3CA370', '#8B6CD9', '#5A6B86']
/** 미리 알림 선택지 [분, 표시]. null = 없음, 0 = 출발 시각에 */
export const PRE_OPTIONS = [[null, '없음'], [0, '출발 시각에'], [5, '5분 전'], [10, '10분 전'], [15, '15분 전'], [30, '30분 전'], [60, '1시간 전'], [120, '2시간 전'], [1440, '1일 전']]
export const preText = (m) => (PRE_OPTIONS.find((o) => o[0] === (m == null ? null : Number(m))) || [0, `${m}분 전`])[1]

/** 색·알림 기본값 채우기 (서버가 비워 보낸 값 포함) */
function normalize(s) {
  return { color: SCHEDULE_COLORS[0], on: true, pre: null, lead: 5, src: '직접', ...s }
}
/** 화면 폼 → 서버 본문 (서버가 모르는 키는 보내지 않는다) */
function toBody(s) {
  return {
    title: s.title || '',
    color: s.color || SCHEDULE_COLORS[0],
    on: s.on !== false,
    date: s.date,
    time: s.time,
    from: s.from || null,
    to: s.to || null,
    itinerary: s.itinerary || null,
    source: s.source || '',
    pre: s.pre == null ? null : Number(s.pre),
    lead: s.lead == null ? 5 : Number(s.lead),
    src: s.src || '직접',
    gcalId: s.gcalId || null,
  }
}

/**
 * Schedule = { id, title, color, on(알림 받기), date:'YYYY-MM-DD', time:'HH:mm'(출발 시각), from:{name,lat,lng}|null, to:{name,lat,lng}|null,
 *              itinerary: Itinerary(스냅샷) | null, source:'KAKAO'|'TMAP'|'MOCK'|'', pre: 분|null(미리 알림), lead: 분(출발 알림을 나갈 시각보다 먼저),
 *              src:'직접'|'google', gcalId?: 구글 캘린더 일정 id(중복 가져오기 방지), createdAt }
 */
export const useScheduleStore = defineStore('schedule', {
  state: () => ({
    list: [],
    loading: false,
    loaded: false, // 이번 세션에서 서버 목록을 한 번이라도 받아왔는지
    ownerId: null, // 지금 목록이 누구 것인지 — 계정이 바뀌면 다시 불러온다
  }),
  getters: {
    /** 날짜별 (시각 순) */
    byDate: (s) => (date) => s.list.filter((x) => x.date === date).sort((a, b) => (a.time || '').localeCompare(b.time || '')),
    /** 일정이 있는 날짜 집합 (달력 표시용) */
    dates: (s) => new Set(s.list.map((x) => x.date)),
    get: (s) => (id) => s.list.find((x) => String(x.id) === String(id)) || null,
    /** 구글 캘린더에서 이미 가져온 일정 id 집합 */
    importedGcalIds: (s) => new Set(s.list.filter((x) => x.gcalId).map((x) => x.gcalId)),
    /** 오늘 이후(오늘 포함) 일정을 날짜·시각 순으로 */
    upcoming: (s) => (todayIso, nowHHMM) =>
      s.list
        .filter((x) => x.date > todayIso || (x.date === todayIso && (x.time || '') >= (nowHHMM || '')))
        .sort((a, b) => (a.date + a.time).localeCompare(b.date + b.time)),
  },
  actions: {
    /** 서버에서 내 일정 목록을 받아온다. 비회원이면 빈 목록 */
    async load() {
      const auth = useAuthStore()
      this.ownerId = auth.user?.id ?? null
      if (!auth.isLoggedIn) {
        this.list = []
        this.loaded = true
        return this.list
      }
      this.loading = true
      try {
        this.list = (await api.listSchedules()).map(normalize)
        this.loaded = true
      } catch (e) {
        this.list = []
      } finally {
        this.loading = false
      }
      return this.list
    },
    /** 화면 진입 때 한 번만 불러오기. 계정이 바뀌었으면 다시 불러온다 */
    async ensureLoaded() {
      const me = useAuthStore().user?.id ?? null
      if (this.loading) return this.list
      if (this.loaded && this.ownerId === me) return this.list
      return this.load()
    },
    /** 등록·수정. 저장된 일정을 돌려준다 (화면이 saved.id 로 이동한다) */
    async save(input) {
      const body = toBody(input)
      const saved = normalize(input.id ? await api.updateSchedule(input.id, body) : await api.createSchedule(body))
      const i = this.list.findIndex((x) => String(x.id) === String(saved.id))
      if (i >= 0) this.list[i] = saved
      else this.list.push(saved)
      return saved
    },
    async remove(id) {
      await api.deleteSchedule(id)
      this.list = this.list.filter((x) => String(x.id) !== String(id))
    },
    /** 삭제 되돌리기 — 지웠던 내용을 그대로 다시 등록한다 (id 는 서버가 새로 준다) */
    async restore(schedule) {
      if (!schedule) return null
      return this.save({ ...schedule, id: undefined })
    },
    /** 로그아웃·계정 전환 때 목록을 비운다 */
    clear() {
      this.list = []
      this.loaded = false
      this.ownerId = null
    },
  },
})
