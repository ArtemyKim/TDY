// 앱 안 알림 — 앱이 열려 있는 동안에는 푸시가 안 와도 화면에서 루틴 출발 알림과 스케줄러 일정 알림이 울리게 한다 (FR-07).
//
// 왜 필요한가: 출발 알림은 원래 웹 푸시로만 전달된다. 그런데 푸시는 "그 계정으로 알림을 켠 브라우저"가 있어야 하고,
// 윈도우 방해 금지(화면 복제·발표 중 자동으로 켜짐)나 브라우저 알림 차단이 걸려 있으면 서버가 보냈어도 화면에는 아무것도 안 뜬다.
// 시연처럼 앱을 띄워 놓고 보는 상황에서는 푸시에 기대지 않고 앱이 직접 울리는 편이 확실하다.
//
// 동작
//   ① 로그인해 있는 동안 30초마다 GET /routines 로 각 루틴의 departSentAt(오늘 출발 알림을 보낸 시각)을 본다
//   ② 보낸 지 10분이 안 됐고 이 브라우저에서 아직 안 울린 것이면: 알림음 + 진동 + 알림 화면(/notification/{id})으로 이동
//   ③ 같은 내용의 푸시 알림이 이미 떠 있으면 그대로 두고, 안 떠 있으면(구독 없음·누락) 브라우저 알림 권한이 있을 때 로컬 알림을 띄운다
//   ④ 스케줄러 일정도 같은 방식: GET /schedules 의 leadSentAt(출발 알림)·preSentAt(미리 알림)을 본다
//   울린 알림은 localStorage 에 적어 두어 새로고침하거나 탭을 여러 개 열어도 한 번만 울린다.
//
// 덤: 로그인했을 때 이 브라우저에 알림 권한이 이미 있으면 그 계정의 푸시 구독을 자동으로 등록한다
//     (예전에는 설정 화면에서 알림을 켠 계정만 등록돼서, 새로 만든 계정은 서버가 보내도 받을 곳이 없었다).
import { onMounted, onBeforeUnmount, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'
import { usePush } from '@/composables/usePush'
import { listRoutines } from '@/api/routine'
import { listSchedules } from '@/api/schedule'
import { beep, swRegistration, alreadyShown, localNotify, sleep, PUSH_WAIT_MS } from '@/composables/useEmergencyAlarm'

const POLL_MS = 30000
const FRESH_MS = 10 * 60000 // 보낸 지 이보다 오래된 알림은 뒤늦게 울리지 않는다 (앱을 한참 뒤에 켠 경우)
const SEEN_KEY = 'tdy.alarmSeen'

function loadSeen() {
  try { return JSON.parse(localStorage.getItem(SEEN_KEY) || '[]') } catch (e) { return [] }
}
/** 이미 울린 알림인지 확인하고, 아니면 울린 것으로 적는다. 처음이면 true */
function markSeen(key) {
  const seen = loadSeen()
  if (seen.includes(key)) return false
  seen.push(key)
  try { localStorage.setItem(SEEN_KEY, JSON.stringify(seen.slice(-50))) } catch (e) { /* 저장 못 해도 이번 한 번은 울린다 */ }
  return true
}

export function useRoutineAlarmWatcher() {
  const auth = useAuthStore()
  const router = useRouter()
  const { toast } = useToast()
  const push = usePush()
  let timer = null

  async function ring(r) {
    const url = `/notification/${r.id}`
    const title = `출발 알림 · ${r.name}`
    const body = `출발할 시간이에요 — ${r.from?.name || r.fromName || ''} → ${r.to?.name || r.toName || ''}`
    beep()
    try { navigator.vibrate?.([200, 100, 200, 100, 400]) } catch (e) { /* ignore */ }
    toast(title)
    router.push(url)
    // 푸시가 이미 떴으면 그걸로 충분. 조금 기다려도 없으면 같은 tag 의 로컬 알림으로 대신한다 (어느 경우든 알림은 하나)
    const reg = await swRegistration()
    if (!reg) return
    for (let waited = 0; waited < PUSH_WAIT_MS; waited += 250) {
      if (await alreadyShown(reg, r.id)) return
      await sleep(250)
    }
    await localNotify(reg, r.id, title, body, url)
  }

  /**
   * 스케줄러 일정 알림 (미리 알림 · 출발 알림). 출발 알림은 일정 지도(경로가 없으면 스케줄러)로 넘어가고,
   * 미리 알림은 보던 화면을 그대로 두고 소리·토스트·알림만 띄운다.
   */
  async function ringSchedule(s, kind) {
    const depart = kind === 'DEPART'
    const tag = `tdy-SCHEDULE_${kind}-${s.id}`
    const title = `${depart ? '출발 알림' : '일정 미리 알림'} · ${s.title}`
    const body = `${s.time} 출발 — ${s.from?.name || '?'} → ${s.to?.name || '?'}`
    const url = s.itinerary ? `/schedules/${s.id}/map` : '/schedules'
    beep()
    try { navigator.vibrate?.([200, 100, 200, 100, 400]) } catch (e) { /* ignore */ }
    toast(`${title} · ${s.time} 출발`)
    if (depart) router.push(url)
    const reg = await swRegistration()
    if (!reg) return
    try {
      // 푸시가 이미 떠 있으면(같은 주소로 가는 알림) 그대로 두고, 없으면 로컬 알림으로 대신한다
      for (let waited = 0; waited < PUSH_WAIT_MS; waited += 250) {
        const shown = await reg.getNotifications()
        if (shown.some((n) => n.data?.url === url && String(n.data?.type || '').startsWith('SCHEDULE_'))) return
        await sleep(250)
      }
      await reg.showNotification(title, {
        body, icon: '/icons/icon-192.png', badge: '/icons/icon-192.png', tag, renotify: true,
        vibrate: [200, 100, 200, 100, 400], data: { url, type: `SCHEDULE_${kind}` },
      })
    } catch (e) { /* 알림 권한·서비스워커 문제 — 화면 알림으로 충분 */ }
  }

  const fresh = (iso) => {
    const ms = iso ? new Date(iso).getTime() : NaN
    return !Number.isNaN(ms) && Date.now() - ms <= FRESH_MS
  }

  async function check() {
    if (!auth.isLoggedIn) return
    // 서버가 꺼져 있거나 한쪽이 실패하면 그쪽만 건너뛰고 다음 회차에 다시
    const [routines, schedules] = await Promise.all([listRoutines().catch(() => []), listSchedules().catch(() => [])])
    for (const r of routines || []) {
      if (fresh(r.departSentAt) && markSeen(`${r.id}@${r.departSentAt}`)) await ring(r)
    }
    for (const s of schedules || []) {
      if (fresh(s.leadSentAt) && markSeen(`s${s.id}@D${s.leadSentAt}`)) await ringSchedule(s, 'DEPART')
      else if (fresh(s.preSentAt) && !s.leadSentAt && markSeen(`s${s.id}@P${s.preSentAt}`)) await ringSchedule(s, 'PRE')
    }
  }

  /** 로그인 직후: 알림 권한이 이미 있으면 이 브라우저를 그 계정의 푸시 수신처로 등록 (권한 창을 새로 띄우지는 않는다) */
  function subscribeIfAllowed() {
    try {
      if (push.supported && Notification.permission === 'granted') push.subscribe().catch(() => {})
    } catch (e) { /* ignore */ }
  }

  function start() {
    stop()
    if (!auth.isLoggedIn) return
    subscribeIfAllowed()
    check()
    timer = setInterval(check, POLL_MS)
  }
  function stop() {
    clearInterval(timer)
    timer = null
  }

  onMounted(start)
  watch(() => auth.isLoggedIn, start)
  onBeforeUnmount(stop)
}
