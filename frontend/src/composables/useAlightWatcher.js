// 하차 알림 감시 — 루틴 phase DEPARTED/ARRIVING 이고 하차 알림이 켜져 있으면 GPS 를 보다가 대상 경로의 마지막 하차 정류장 300m 안에서 로컬 알림 1회 (API.md §9, DESIGN.md §4)
import { watch, onUnmounted } from 'vue'
import { useGeolocation } from '@/composables/useGeolocation'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'
import { distanceM } from '@/utils/geo'
import { todayISO } from '@/utils/time'

const ALIGHT_RADIUS_M = 300
const FIRED_KEY = 'tdy.alightFired' // "routineId:날짜" — 하루 한 번만

function alreadyFired(key) {
  try {
    return localStorage.getItem(FIRED_KEY) === key
  } catch (e) {
    return false
  }
}
function markFired(key) {
  try {
    localStorage.setItem(FIRED_KEY, key)
  } catch (e) {
    /* ignore */
  }
}

/**
 * @param {import('vue').Ref<object|null>} statusRef RoutineStatus
 */
export function useAlightWatcher(statusRef) {
  const geo = useGeolocation()
  const auth = useAuthStore()
  const { toast } = useToast()
  let watching = false

  /** 대상 경로의 마지막 하차 지점 { name, lat, lng } (없으면 null) */
  function alightPoint(st) {
    const its = st?.routine?.itineraries || []
    const it = its.find((x) => String(x.id) === String(st.targetItineraryId)) || its[0]
    if (!it || it.lastLat == null || it.lastLng == null) return null
    const legs = it.itinerary?.legs || []
    const lastT = [...legs].reverse().find((l) => l.mode !== 'WALK')
    return { name: lastT?.to?.name || '하차 정류장', lat: Number(it.lastLat), lng: Number(it.lastLng) }
  }

  function shouldWatch(st) {
    if (!st || !st.routine) return false
    const phaseOk = st.phase === 'DEPARTED' || st.phase === 'ARRIVING'
    const userOn = auth.settings.alightAlarm !== false
    const routineOn = st.routine.alightAlarm !== false
    return phaseOk && userOn && routineOn && !!alightPoint(st)
  }

  function fire(st) {
    const key = `${st.routine.id}:${todayISO()}`
    if (alreadyFired(key)) return
    markFired(key)
    const body = `${alightPoint(st)?.name || ''} 정류장이 가까워요. 다음 정류장에서 내리세요`
    toast('다음 정류장에서 내리세요')
    try {
      if ('Notification' in window && Notification.permission === 'granted') {
        // 서비스워커가 있으면 그쪽으로(백그라운드에서도 표시), 없으면 페이지 알림
        if (navigator.serviceWorker?.ready) {
          navigator.serviceWorker.ready.then((reg) => reg.showNotification('탈때야 · 하차 알림', { body, icon: '/icons/icon-192.png', tag: 'tdy-alight' }))
        } else {
          new Notification('탈때야 · 하차 알림', { body, icon: '/icons/icon-192.png' })
        }
      }
    } catch (e) {
      /* 알림 미지원 환경 */
    }
    stop()
  }

  function start(st) {
    if (watching) return
    watching = true
    geo.watch((pos) => {
      const cur = statusRef.value
      if (!shouldWatch(cur)) return
      const p = alightPoint(cur)
      const d = p ? distanceM(pos, p) : Infinity
      if (d <= ALIGHT_RADIUS_M) fire(cur)
    })
  }
  function stop() {
    if (!watching) return
    watching = false
    geo.stop()
  }

  watch(
    statusRef,
    (st) => {
      if (shouldWatch(st)) start(st)
      else stop()
    },
    { immediate: true, deep: true },
  )
  onUnmounted(stop)

  return { stop }
}
