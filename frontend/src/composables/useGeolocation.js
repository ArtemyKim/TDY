// 현재 위치(GPS) 컴포저블 — 1회 조회 + 감시, 실패 시 기본 좌표(서울시청) (FR-01, FR-02 '내 위치')
import { ref, onUnmounted } from 'vue'
import { DEFAULT_CENTER } from '@/utils/geo'

export function useGeolocation() {
  const position = ref(null) // { lat, lng, accuracy }
  const error = ref('')
  const loading = ref(false)
  let watchId = null

  const supported = typeof navigator !== 'undefined' && 'geolocation' in navigator

  /** 현재 위치 1회 조회. 실패하면 기본 좌표를 돌려주되 error 에 사유 기록 */
  function locate(options = { enableHighAccuracy: true, timeout: 8000, maximumAge: 30000 }) {
    return new Promise((resolve) => {
      if (!supported) {
        error.value = '이 브라우저는 위치 기능을 지원하지 않아요'
        resolve({ ...DEFAULT_CENTER, fallback: true })
        return
      }
      loading.value = true
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          loading.value = false
          error.value = ''
          position.value = {
            lat: pos.coords.latitude,
            lng: pos.coords.longitude,
            accuracy: pos.coords.accuracy,
          }
          resolve(position.value)
        },
        (err) => {
          loading.value = false
          error.value =
            err.code === 1 ? '위치 권한이 거부되었어요' : '위치를 가져오지 못했어요'
          resolve({ ...DEFAULT_CENTER, fallback: true })
        },
        options,
      )
    })
  }

  /** 위치 감시 시작 (메신저 100m 판정, 하차 알림 300m 감시 등) */
  function watch(cb) {
    if (!supported || watchId != null) return
    watchId = navigator.geolocation.watchPosition(
      (pos) => {
        position.value = { lat: pos.coords.latitude, lng: pos.coords.longitude, accuracy: pos.coords.accuracy }
        cb && cb(position.value)
      },
      () => {},
      { enableHighAccuracy: true, maximumAge: 10000 },
    )
  }

  function stop() {
    if (watchId != null && supported) navigator.geolocation.clearWatch(watchId)
    watchId = null
  }

  onUnmounted(stop)

  return { position, error, loading, supported, locate, watch, stop }
}
