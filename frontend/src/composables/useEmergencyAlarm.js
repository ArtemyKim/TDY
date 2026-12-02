// 비상 알림 — 서버 푸시가 간헐적으로 안 올 때를 대비해, 버튼 한 번으로 선택한 루틴의 출발 알림을 "지금" 울린다.
// 알림은 **한 개만** 뜨게 한다:
//   ① 서버에 POST /routines/{id}/alarm → 평소 출발 알림과 같은 푸시 발송 (서버가 문구를 만들어 돌려줌)
//   ② 잠시 기다려 푸시 알림이 실제로 떴는지 확인(서비스워커 getNotifications, 푸시와 같은 tag) → 안 떴을 때만 로컬 알림으로 대신 띄움
//   ③ 앱 안에서 소리(짧은 알림음 2회) + 진동 + 잠금화면 알림 화면(/notification/{id})으로 이동
// ①이 실패해도(서버 꺼짐·네트워크) ②③은 루틴 정보만으로 울린다.
import { useRouter } from 'vue-router'
import { fireAlarm } from '@/api/routine'
import { useToast } from '@/composables/useToast'

/** 알림음 파일 — frontend/public/sounds/alarm.mp3 를 넣거나 바꾸면 그 소리가 난다 (크롬·엣지 기준) */
const ALARM_SOUND = '/sounds/alarm.mp3'

/** 알림음 재생. 파일이 없거나 재생하지 못하면 합성음(synthBeep)으로 대신한다.
 *  사용자가 버튼을 눌러 시작한 동작이라 자동재생 제한에 걸리지 않는다
 *  (useRoutineAlarmWatcher 도 쓴다 — 그쪽은 버튼 없이 울리므로, 페이지를 한 번도 누르지 않은 상태면 브라우저가 소리를 막을 수 있다) */
export function beep() {
  new Audio(ALARM_SOUND).play().catch(synthBeep)
}

/** 짧은 합성음 두 번 (WebAudio — 파일 없이) */
function synthBeep() {
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) return
    const ctx = new Ctx()
    const at = (t0) => {
      const o = ctx.createOscillator()
      const g = ctx.createGain()
      o.type = 'sine'
      o.frequency.value = 880
      g.gain.setValueAtTime(0.0001, t0)
      g.gain.exponentialRampToValueAtTime(0.4, t0 + 0.02)
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.35)
      o.connect(g).connect(ctx.destination)
      o.start(t0)
      o.stop(t0 + 0.4)
    }
    at(ctx.currentTime)
    at(ctx.currentTime + 0.5)
    setTimeout(() => ctx.close().catch(() => {}), 1500)
  } catch (e) { /* 소리는 보조 수단 — 실패해도 계속 */ }
}

/** 푸시 수신(sw.js)과 같은 tag — 같은 tag 의 알림은 브라우저가 하나로 합쳐 두 번 뜨지 않는다 */
const tagOf = (routineId) => `tdy-DEPART-${routineId}`
export const PUSH_WAIT_MS = 2500 // 푸시가 도착할 때까지 기다리는 시간. 이 안에 안 뜨면 로컬 알림으로 대신

export async function swRegistration() {
  try {
    if (!('Notification' in window) || Notification.permission !== 'granted') return null
    return (await navigator.serviceWorker?.ready) || null
  } catch (e) {
    return null
  }
}
/** 그 루틴의 알림이 지금 떠 있는가 (푸시가 이미 도착했는지) */
export async function alreadyShown(reg, routineId) {
  try {
    const list = await reg.getNotifications({ tag: tagOf(routineId) })
    return list.length > 0
  } catch (e) {
    return false
  }
}
/** 서비스워커로 로컬 알림 (푸시가 안 왔을 때의 대체). 권한이 없으면 false */
export async function localNotify(reg, routineId, title, body, url) {
  try {
    await reg.showNotification(title, {
      body,
      icon: '/icons/icon-192.png',
      badge: '/icons/icon-192.png',
      tag: tagOf(routineId),
      renotify: true,
      vibrate: [200, 100, 200, 100, 400],
      data: { url, type: 'DEPART', routineId },
    })
    return true
  } catch (e) {
    return false
  }
}
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

export function useEmergencyAlarm() {
  const router = useRouter()
  const { toast } = useToast()

  /** @param routine { id, name, fromName, toName } */
  async function fire(routine) {
    const url = `/notification/${routine.id}`
    let title = `출발 알림 · ${routine.name}`
    let body = `지금 출발하세요 — ${routine.fromName || routine.from?.name || ''} → ${routine.toName || routine.to?.name || ''}`
    let pushed = false
    try {
      const p = await fireAlarm(routine.id) // { type, title, body, routineId, url }
      if (p?.title) title = p.title
      if (p?.body) body = p.body
      pushed = true
    } catch (e) {
      /* 서버가 안 되면 아래 로컬 알림만으로 간다 */
    }
    beep()
    try { navigator.vibrate?.([200, 100, 200, 100, 400]) } catch (e) { /* ignore */ }
    router.push(url) // 화면은 바로 넘기고, 알림 확인은 뒤에서

    const reg = await swRegistration()
    if (!reg) {
      toast(pushed ? '푸시를 보냈어요 · 브라우저 알림 권한이 없어 화면으로만 띄워요' : '서버에 연결하지 못해 화면으로만 띄웠어요')
      return
    }
    // 푸시가 오면 그걸로 끝. 기다려도 안 오면(간헐적 누락·서버 꺼짐) 같은 내용을 로컬 알림으로 띄운다 → 어느 경우든 알림은 하나
    if (pushed) {
      for (let waited = 0; waited < PUSH_WAIT_MS; waited += 250) {
        if (await alreadyShown(reg, routine.id)) return toast('알림을 울렸어요')
        await sleep(250)
      }
    }
    const shown = await localNotify(reg, routine.id, title, body, url)
    toast(shown ? (pushed ? '푸시가 늦어 이 기기 알림으로 울렸어요' : '서버에 연결하지 못해 이 기기에서만 울렸어요') : '알림을 띄우지 못했어요 · 화면으로만 안내해요')
  }

  return { fire }
}
