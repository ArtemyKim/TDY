// 스케줄러 스토어 — 날짜·시각이 있는 일정(출발 → 도착 + 선택 경로 스냅샷). **계정별로 서버에 저장**한다 (API.md §9-1, /api/schedules 🔒).
// 루틴과 달리 요일 반복이 아니라 "특정 날짜 한 번". 화면은 로그인한 사용자만 들어온다 (router requiresAuth).
// 화면은 프로토타입(월간 달력 + 설정 행 폼)을 따르고, 저장 구조(출발·도착·출발 시각·경로 선택)는 그대로 둔다.
import { defineStore } from 'pinia'
import * as scheduleApi from '@/api/schedule'
import { useAuthStore } from '@/stores/auth'

/** 예전 버전이 브라우저에 저장하던 키 — 처음 로그인해서 불러올 때 서버로 옮기고 지운다 */
const OLD_KEY = 'tdy.schedules'

/** 일정 색 후보 (프로토타입 SCOLORS) */
export const SCHEDULE_COLORS = ['#4472B8', '#E8705F', '#E79A2E', '#3CA370', '#8B6CD9', '#5A6B86']
/** 미리 알림 선택지 [분, 표시]. null = 없음, 0 = 출발 시각에 */
export const PRE_OPTIONS = [[null, '없음'], [0, '출발 시각에'], [5, '5분 전'], [10, '10분 전'], [15, '15분 전'], [30, '30분 전'], [60, '1시간 전'], [120, '2시간 전'], [1440, '1일 전']]
export const preText = (m) => (PRE_OPTIONS.find((o) => o[0] === (m == null ? null : Number(m))) || [0, `${m}분 전`])[1]

/** 서버로 보낼 모양 (id·createdAt 은 서버가 정한다) */
function body(s) {
  const { id, createdAt, ...rest } = s
  return rest
}

/**
 * Schedule = { id, title, color, on(알림 받기), date:'YYYY-MM-DD', time:'HH:mm'(출발 시각), from:{name,lat,lng}, to:{name,lat,lng},
 *              itinerary: Itinerary(스냅샷) | null, source:'KAKAO'|'TMAP'|'MOCK'|'', pre: 분|null(미리 알림), lead: 분(출발 알림을 나갈 시각보다 먼저),
 *              src:'직접'|'google'|'kakao'(어디서 온 일정인지), gcalId?: 구글 캘린더 일정 id, kcalId?: 톡캘린더 일정 id
 *              (가져온 일정이면 중복 가져오기 방지, 우리가 등록한 일정이면 수정·삭제에 쓴다), gcalLoc?: 가져온 캘린더의 장소 원문, createdAt }
 */
export const useScheduleStore = defineStore('schedule', {
  state: () => ({
    list: [],
    loadedFor: null, // 불러온 사용자 id — 다른 계정으로 바뀌면 다시 불러온다
  }),
  getters: {
    /** 날짜별 (시각 순) */
    byDate: (s) => (date) => s.list.filter((x) => x.date === date).sort((a, b) => (a.time || '').localeCompare(b.time || '')),
    /** 일정이 있는 날짜 집합 (달력 표시용) */
    dates: (s) => new Set(s.list.map((x) => x.date)),
    get: (s) => (id) => s.list.find((x) => String(x.id) === String(id)) || null,
    /** 구글 캘린더에서 이미 가져온 일정 id 집합 */
    importedGcalIds: (s) => new Set(s.list.filter((x) => x.gcalId).map((x) => x.gcalId)),
    /** 외부 캘린더 일정 id 집합 — field: 'gcalId'(구글) | 'kcalId'(톡캘린더). 가져온 것과 우리가 등록한 것 모두 */
    importedIds: (s) => (field) => new Set(s.list.filter((x) => x[field]).map((x) => x[field])),
    /** 오늘 이후(오늘 포함) 일정을 날짜·시각 순으로 */
    upcoming: (s) => (todayIso, nowHHMM) =>
      s.list
        .filter((x) => x.date > todayIso || (x.date === todayIso && (x.time || '') >= (nowHHMM || '')))
        .sort((a, b) => (a.date + a.time).localeCompare(b.date + b.time)),
  },
  actions: {
    /** 지금 로그인한 계정의 일정을 (아직 안 불러왔으면) 불러온다. 화면마다 onMounted 에서 부른다 */
    async ensureLoaded() {
      const uid = useAuthStore().user?.id ?? null
      if (uid == null) { this.clear(); return }
      if (this.loadedFor === uid) return
      this.list = await scheduleApi.listSchedules()
      this.loadedFor = uid
      await this.migrateOld()
    },
    /** 예전 브라우저 저장 일정을 지금 계정으로 한 번 옮긴다 (실패한 것은 브라우저에 남겨 다음에 다시 시도) */
    async migrateOld() {
      let old = []
      try { old = JSON.parse(localStorage.getItem(OLD_KEY) || '[]') } catch (e) { old = [] }
      if (!Array.isArray(old) || !old.length) return
      const left = []
      for (const s of old) {
        if (s.gcalId && this.importedGcalIds.has(s.gcalId)) continue
        try { this.list.push(await scheduleApi.createSchedule(body({ ...s, title: s.title || s.to?.name || '일정' }))) } catch (e) { left.push(s) }
      }
      try { left.length ? localStorage.setItem(OLD_KEY, JSON.stringify(left)) : localStorage.removeItem(OLD_KEY) } catch (e) { /* ignore */ }
    },
    async save(input) {
      const saved = input.id ? await scheduleApi.updateSchedule(input.id, body(input)) : await scheduleApi.createSchedule(body(input))
      const i = this.list.findIndex((x) => String(x.id) === String(saved.id))
      if (i >= 0) this.list[i] = saved
      else this.list.push(saved)
      return saved
    },
    async remove(id) {
      await scheduleApi.deleteSchedule(id)
      this.list = this.list.filter((x) => String(x.id) !== String(id))
    },
    /** 삭제 되돌리기 — 지웠던 일정을 같은 내용으로 다시 만든다 (id 는 새로 받는다) */
    async restore(schedule) {
      if (!schedule) return
      return this.save({ ...schedule, id: undefined })
    },
    clear() {
      this.list = []
      this.loadedFor = null
    },
  },
})
