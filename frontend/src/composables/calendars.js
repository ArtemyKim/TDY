// 연결할 수 있는 외부 캘린더 전체(구글 캘린더·카카오 톡캘린더)를 한꺼번에 다루는 동작 — 일정 수정·목록·연동 화면이 쓴다.
import { useScheduleStore } from '@/stores/schedule'
import { google } from '@/composables/useGcal'
import { kakao } from '@/composables/useKcal'

export const links = [google, kakao]
const names = (list) => list.map((l) => l.label).join('·')

/** 로그인이 끊겨 등록이 밀려 있는 캘린더 (있으면 이어서 로그인하러 간다) */
export const nextLoginNeeded = () => links.find((l) => l.connected.value && !l.hasToken() && l.hasPendingUpsert()) || null

/**
 * 일정을 저장한 뒤 부른다. wants = { gcal: true|false, kcal: … } ("○○에도 등록" 토글).
 * 로그인이 필요한 캘린더가 있으면 그 로그인 화면으로 떠나고 { redirect: true } — 돌아오면 캘린더 연동 화면이 밀린 등록을 처리하고 after 로 보낸다.
 * 아니면 { note: 토스트에 덧붙일 말 }
 */
export async function syncScheduleAll(saved, wants, after = '') {
  let s = saved
  const by = { synced: [], removed: [], login: [], failed: [] }
  let failMsg = ''
  for (const l of links) {
    let r
    try { r = await l.syncSchedule(s, !!wants[l.key]) } catch (e) { r = { state: 'failed', message: e?.message, schedule: s } }
    s = r.schedule || s // 앞 캘린더가 기록한 일정 id 를 뒤 캘린더 저장이 덮어쓰지 않게 최신 일정을 넘긴다
    if (by[r.state]) by[r.state].push(l)
    if (r.state === 'failed') failMsg = r.message || '오류'
  }
  if (by.login.length) {
    const err = by.login[0].connect(after)
    if (!err) return { redirect: true, note: ` · ${names(by.login)}에 등록하러 로그인으로 가요` }
    by.failed.push(...by.login)
    failMsg = err
  }
  let note = ''
  if (by.synced.length) note += ` · ${names(by.synced)}에도 반영했어요`
  if (by.removed.length) note += ` · ${names(by.removed)}에서는 뺐어요`
  if (by.failed.length) note += ` · ${names(by.failed)}에는 반영하지 못했어요 (${failMsg})`
  return { redirect: false, note }
}

/**
 * 일정을 지운 뒤 부른다 — 우리가 등록했던 캘린더에서도 지운다(로그인이 끊겼으면 다음 로그인 때).
 * { note: 토스트에 덧붙일 말, undo(): 삭제 되돌리기 — 일정을 되살리고, 캘린더에서 이미 지운 것은 새로 등록 }
 */
export async function removeFromCalendars(s) {
  const done = []
  for (const l of links) {
    let r
    try { r = await l.removeEvent(s) } catch (e) { r = { gone: false, pending: false } }
    if (r.gone || r.pending) done.push({ link: l, gone: r.gone })
  }
  const gone = done.filter((d) => d.gone).map((d) => d.link)
  const later = done.filter((d) => !d.gone).map((d) => d.link)
  let note = ''
  if (gone.length) note += ` · ${names(gone)}에서도 지웠어요`
  if (later.length) note += ` · ${names(later)}에서는 다음 로그인 때 지워져요`
  return { note, undo: () => restore(s, done) }
}
async function restore(s, done) {
  const schedules = useScheduleStore()
  const base = { ...s }
  for (const d of done) {
    if (d.gone) base[d.link.idField] = null // 캘린더에서 이미 지웠다 → 아래에서 새로 등록
    else d.link.dropPending({ type: 'delete', eid: s[d.link.idField] }) // 아직 안 지웠다 → 삭제 예약만 취소
  }
  let cur = await schedules.restore(base)
  for (const d of done.filter((x) => x.gone)) {
    try {
      if (!d.link.hasToken()) throw new Error('login')
      cur = await schedules.save({ ...cur, [d.link.idField]: await d.link.upsertEvent(cur) })
    } catch (e) {
      d.link.addPending({ type: 'upsert', id: cur.id }) // 다음 로그인 때 다시 등록
    }
  }
  return cur
}
