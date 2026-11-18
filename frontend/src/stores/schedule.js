// 스케줄러 스토어 — 날짜·시각이 있는 일정(출발 → 도착 + 선택 경로 스냅샷). 시연용으로 **브라우저(localStorage)에만** 저장한다.
// 서버·로그인 없이 동작. 루틴과 달리 요일 반복이 아니라 "특정 날짜 한 번". 나중에 서버 저장으로 바꾸면 이 스토어만 교체하면 된다.
// 화면은 프로토타입(월간 달력 + 설정 행 폼)을 따르고, 저장 구조(출발·도착·출발 시각·경로 선택)는 그대로 둔다.
import { defineStore } from 'pinia'

const KEY = 'tdy.schedules'

/** 일정 색 후보 (프로토타입 SCOLORS) */
export const SCHEDULE_COLORS = ['#4472B8', '#E8705F', '#E79A2E', '#3CA370', '#8B6CD9', '#5A6B86']
/** 미리 알림 선택지 [분, 표시]. null = 없음, 0 = 출발 시각에 */
export const PRE_OPTIONS = [[null, '없음'], [0, '출발 시각에'], [5, '5분 전'], [10, '10분 전'], [15, '15분 전'], [30, '30분 전'], [60, '1시간 전'], [120, '2시간 전'], [1440, '1일 전']]
export const preText = (m) => (PRE_OPTIONS.find((o) => o[0] === (m == null ? null : Number(m))) || [0, `${m}분 전`])[1]

function load() {
  try {
    const raw = localStorage.getItem(KEY)
    const list = raw ? JSON.parse(raw) : []
    return Array.isArray(list) ? list.map(normalize) : []
  } catch (e) {
    return []
  }
}
function persist(list) {
  try { localStorage.setItem(KEY, JSON.stringify(list)) } catch (e) { /* 저장 공간 없음 등 — 메모리로만 */ }
}
/** 예전에 저장된 일정(색·알림 설정이 없던 버전)도 같은 모양으로 맞춘다 */
function normalize(s) {
  return { color: SCHEDULE_COLORS[0], on: true, pre: null, lead: 5, src: '직접', ...s }
}

/**
 * Schedule = { id, title, color, on(알림 받기), date:'YYYY-MM-DD', time:'HH:mm'(출발 시각), from:{name,lat,lng}, to:{name,lat,lng},
 *              itinerary: Itinerary(스냅샷) | null, source:'KAKAO'|'TMAP'|'MOCK'|'', pre: 분|null(미리 알림), lead: 분(출발 알림을 나갈 시각보다 먼저),
 *              src:'직접'|'google', gcalId?: 구글 캘린더 일정 id(중복 가져오기 방지), createdAt }
 */
export const useScheduleStore = defineStore('schedule', {
  state: () => ({
    list: load(),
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
    save(input) {
      const now = new Date().toISOString()
      if (input.id) {
        const i = this.list.findIndex((x) => String(x.id) === String(input.id))
        if (i >= 0) this.list[i] = normalize({ ...this.list[i], ...input })
        else this.list.push(normalize({ ...input, createdAt: now }))
      } else {
        const id = Date.now().toString(36) + Math.random().toString(36).slice(2, 6)
        this.list.push(normalize({ ...input, id, createdAt: now }))
      }
      persist(this.list)
      return input.id ? this.get(input.id) : this.list[this.list.length - 1]
    },
    remove(id) {
      this.list = this.list.filter((x) => String(x.id) !== String(id))
      persist(this.list)
    },
    /** 삭제 되돌리기 — 지웠던 일정을 그대로 다시 넣는다 */
    restore(schedule) {
      if (!schedule || this.get(schedule.id)) return
      this.list.push(normalize(schedule))
      persist(this.list)
    },
  },
})
