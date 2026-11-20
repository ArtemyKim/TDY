// 비상 알림 단축키 — 화면 어디서든 A·S·D 세 키를 **동시에** 누르면 루틴 출발 알림이 지금 울린다 (useEmergencyAlarm 과 같은 동작).
// 시연 중 버튼을 누르는 게 눈에 띄지 않게 하려는 용도. 입력칸(input/textarea)에 글자를 치는 중에는 동작하지 않는다.
//
// 어느 루틴이 울리나 (로그인 상태에서, 순서대로):
//   ① 오늘 요일에 켜져 있는 루틴 중 알림 시각이 지금 이후로 가장 가까운 것
//   ② 없으면 켜진 루틴 중 첫 번째, 그것도 없으면 첫 루틴
// 한 번 울리면 1.5초 동안은 다시 안 울린다 (키를 누르고 있는 동안 연타 방지).
import { onMounted, onBeforeUnmount } from 'vue'
import { useRoutineStore } from '@/stores/routine'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'
import { useEmergencyAlarm } from '@/composables/useEmergencyAlarm'
import { seoulDate } from '@/utils/time'

export const ALARM_CHORD = ['a', 's', 'd']
const COOLDOWN_MS = 1500
const DAY_CODES = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']

function typingInField(e) {
  const el = e.target
  if (!el) return false
  const tag = (el.tagName || '').toLowerCase()
  return tag === 'input' || tag === 'textarea' || tag === 'select' || el.isContentEditable
}

/** 오늘 울릴 루틴 고르기 — 알림 시각(HH:mm)이 지금 이후로 가장 가까운 것 */
export function pickRoutine(list, at = new Date()) {
  if (!list?.length) return null
  const now = seoulDate(at) // 루틴 요일·알림 시각은 서울 기준
  const today = DAY_CODES[now.getDay()]
  const nowHHMM = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`
  const runsToday = (r) => !r.days || !r.days.length || r.days.includes(today)
  const upcoming = list
    .filter((r) => r.enabled && runsToday(r) && r.alarmTime && r.alarmTime >= nowHHMM)
    .sort((a, b) => a.alarmTime.localeCompare(b.alarmTime))
  return upcoming[0] || list.find((r) => r.enabled) || list[0]
}

export function useAlarmHotkey() {
  const routines = useRoutineStore()
  const auth = useAuthStore()
  const { toast } = useToast()
  const { fire } = useEmergencyAlarm()
  const down = new Set()
  let lastFired = 0

  async function trigger() {
    const now = Date.now()
    if (now - lastFired < COOLDOWN_MS) return
    lastFired = now
    if (!auth.isLoggedIn) return toast('로그인하면 루틴 알림을 울릴 수 있어요')
    try {
      if (!routines.list.length) await routines.load()
    } catch (e) { /* 목록을 못 받아도 있는 것으로 시도 */ }
    const r = pickRoutine(routines.list)
    if (!r) return toast('울릴 루틴이 없어요 · 내 루틴에서 먼저 등록해 주세요')
    await fire(r)
  }
  function onKeyDown(e) {
    if (e.repeat || typingInField(e) || e.ctrlKey || e.metaKey || e.altKey) return
    const k = (e.key || '').toLowerCase()
    if (!ALARM_CHORD.includes(k)) return
    down.add(k)
    if (ALARM_CHORD.every((x) => down.has(x))) {
      e.preventDefault()
      trigger()
    }
  }
  function onKeyUp(e) { down.delete((e.key || '').toLowerCase()) }
  function onBlur() { down.clear() }

  onMounted(() => {
    window.addEventListener('keydown', onKeyDown)
    window.addEventListener('keyup', onKeyUp)
    window.addEventListener('blur', onBlur)
  })
  onBeforeUnmount(() => {
    window.removeEventListener('keydown', onKeyDown)
    window.removeEventListener('keyup', onKeyUp)
    window.removeEventListener('blur', onBlur)
  })
}
