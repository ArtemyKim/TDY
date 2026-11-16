// 외부 캘린더(구글 캘린더·카카오 톡캘린더) 연결의 공통 부분 — 연결 여부, 로그인 왕복(state), 밀린 작업, 일정 저장·삭제 때의 반영.
// 캘린더마다 다른 부분(로그인 주소·토큰·API 모양)은 useGcal.js / useKcal.js 가 link 에 채운다:
//   hasToken(), connect(after), readRedirect(), disconnect(), listEvents(), upsertEvent(schedule), deleteEvent(eventId)
// 규칙
// · 토큰은 메모리에만 둔다(새로고침하면 사라짐). 연결 여부·밀린 작업만 브라우저에 저장.
// · 그 캘린더에서 **가져온** 일정(src 가 그 캘린더)은 원본을 고치거나 지우지 않는다 → writable(s).
// · 토큰이 없을 때 생긴 등록·삭제는 '밀린 작업'에 쌓아 두고, 다음 로그인 직후 flushPending() 이 처리한다.
import { ref } from 'vue'
import { useScheduleStore } from '@/stores/schedule'

export const origin = typeof location !== 'undefined' ? location.origin : ''
export const isHttp = /^https?:$/.test(typeof location !== 'undefined' ? location.protocol : '')
/** 구글·카카오 로그인 뒤 돌아오는 화면 (캘린더 연동). 콘솔의 리디렉션 URI 와 글자 하나까지 같아야 한다 */
export const REDIRECT_URI = origin + '/schedules/sync'

export const lsGet = (k) => { try { return localStorage.getItem(k) || '' } catch (e) { return '' } }
export const lsSet = (k, v) => { try { v ? localStorage.setItem(k, v) : localStorage.removeItem(k) } catch (e) { /* ignore */ } }
/** "로그인이 필요하다"는 오류 (토큰 없음·만료) */
export const authError = (msg = '로그인이 필요해요') => Object.assign(new Error(msg), { auth: true })

/**
 * @param key     저장 키 접두어·식별자 ('gcal' | 'kcal')
 * @param src     이 캘린더에서 가져온 일정의 Schedule.src 값 ('google' | 'kakao')
 * @param idField 이 캘린더의 일정 id 를 담는 Schedule 필드 ('gcalId' | 'kcalId')
 * @param label   화면 문구 ('구글 캘린더' | '톡캘린더')
 */
export function createCalendarLink({ key, src, idField, label }) {
  const K = (n) => `tdy.${key}.${n}`
  const readPending = () => { try { const l = JSON.parse(lsGet(K('pending')) || '[]'); return Array.isArray(l) ? l : [] } catch (e) { return [] } }
  const writePending = (l) => lsSet(K('pending'), l.length ? JSON.stringify(l) : '')
  // 밀린 작업: { type:'upsert', id: 일정 id } | { type:'delete', eid: 캘린더 쪽 일정 id }
  const sameOp = (a, b) => a.type === b.type && String(a.id ?? '') === String(b.id ?? '') && (a.eid ?? '') === (b.eid ?? '')

  const link = {
    key, src, idField, label,
    /** 이 브라우저에서 이 캘린더를 연결한 적이 있는지 (토큰이 살아 있다는 뜻은 아니다) */
    connected: ref(lsGet(K('connected')) === '1'),
    markConnected() { link.connected.value = true; lsSet(K('connected'), '1') },
    clearConnected() { link.connected.value = false; lsSet(K('connected'), ''); writePending([]) },
    /** 우리가 이 캘린더에 쓸 수 있는 일정인지 — 이 캘린더에서 가져온 일정은 원본을 건드리지 않는다 */
    writable: (s) => !!s && s.src !== src,

    /* ----- 로그인 왕복: 떠나기 전 state·돌아올 화면을 적어 두고, 돌아와서 확인한다 ----- */
    beginLogin(after = '') {
      const state = key + '.' + Math.random().toString(36).slice(2) + Date.now().toString(36)
      try { sessionStorage.setItem(K('state'), state); sessionStorage.setItem(K('after'), after || '') } catch (e) { /* ignore */ }
      return state
    },
    endLogin(state) {
      let saved = '', after = ''
      try {
        saved = sessionStorage.getItem(K('state')) || ''
        after = sessionStorage.getItem(K('after')) || ''
        sessionStorage.removeItem(K('state'))
        sessionStorage.removeItem(K('after'))
      } catch (e) { /* ignore */ }
      return { ok: !!saved && saved === state, after }
    },

    /* ----- 밀린 작업 ----- */
    addPending(op) { const l = readPending(); if (!l.some((x) => sameOp(x, op))) writePending([...l, op]) },
    dropPending(op) { writePending(readPending().filter((x) => !sameOp(x, op))) },
    hasPendingUpsert: () => readPending().some((x) => x.type === 'upsert'),
    /** 로그인 직후 밀린 작업을 처리한다. 로그인이 다시 필요하거나 연결이 끊긴 것만 남기고, 나머지 실패는 버린다 */
    async flushPending() {
      const list = readPending()
      if (!list.length || !link.hasToken()) return { done: 0, failed: 0 }
      const schedules = useScheduleStore()
      await schedules.ensureLoaded()
      const left = []
      let done = 0, failed = 0
      for (const p of list) {
        try {
          if (p.type === 'delete') await link.deleteEvent(p.eid ?? p.gcalId) // gcalId: 예전 저장 모양
          else {
            const s = schedules.get(p.id)
            if (!s || !link.writable(s)) continue // 그새 지웠거나 다른 계정
            const eid = await link.upsertEvent(s)
            if (eid !== s[idField]) await schedules.save({ ...s, [idField]: eid })
          }
          done++
        } catch (e) {
          failed++
          if (e.auth || !e.status) left.push(p)
        }
      }
      writePending(left)
      return { done, failed }
    },

    /* ----- 일정 저장·삭제에 붙는 동작 ----- */
    /**
     * 일정을 저장한 뒤 부른다. want = "이 캘린더에도 등록" 토글. 일정이 바뀌면(id 기록) schedule 에 새 일정을 담아 돌려준다.
     * state: 'synced'(등록·수정함) | 'removed'(토글을 꺼서 뺌) | 'login'(로그인이 필요해 밀린 작업으로 남김 — 부른 쪽이 connect)
     *        | 'failed'(message) | 'none'(할 일 없음)
     */
    async syncSchedule(s, want) {
      if (!link.writable(s)) return { state: 'none', schedule: s }
      const schedules = useScheduleStore()
      if (!want) {
        link.dropPending({ type: 'upsert', id: s.id }) // 로그인 전에 밀려 있던 등록도 취소
        if (!s[idField]) return { state: 'none', schedule: s }
        await link.removeEvent(s)
        return { state: 'removed', schedule: await schedules.save({ ...s, [idField]: null }) }
      }
      const needLogin = () => { link.addPending({ type: 'upsert', id: s.id }); return { state: 'login', schedule: s } }
      if (!link.hasToken()) return needLogin()
      try {
        const eid = await link.upsertEvent(s)
        return { state: 'synced', schedule: eid !== s[idField] ? await schedules.save({ ...s, [idField]: eid }) : s }
      } catch (e) {
        return e.auth ? needLogin() : { state: 'failed', message: e.message, schedule: s }
      }
    },
    /**
     * 일정을 지운 뒤 부른다 — 우리가 이 캘린더에 등록했던 일정이면 거기서도 지운다.
     * 토큰이 없으면 밀린 작업으로 남겨 다음 로그인 때 지운다. gone = 캘린더에서 이미 지웠는지
     */
    async removeEvent(s) {
      if (!link.writable(s) || !s[idField]) return { gone: false, pending: false }
      if (link.hasToken()) {
        try {
          await link.deleteEvent(s[idField])
          return { gone: true, pending: false }
        } catch (e) { /* 아래에서 밀린 작업으로 */ }
      }
      link.addPending({ type: 'delete', eid: s[idField] })
      return { gone: false, pending: true }
    },
  }
  return link
}
