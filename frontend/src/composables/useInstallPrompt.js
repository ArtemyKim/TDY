// 홈 화면 추가(PWA 설치) 안내 컴포저블 — Android Chrome beforeinstallprompt 전용 (NFR-05)
import { ref, onMounted, onUnmounted } from 'vue'

let deferredPrompt = null
const canInstall = ref(false)

// beforeinstallprompt 는 앱 로드 직후 한 번만 오므로 모듈 레벨에서 바로 잡아둔다
if (typeof window !== 'undefined') {
  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault()
    deferredPrompt = e
    canInstall.value = true
  })
  window.addEventListener('appinstalled', () => {
    deferredPrompt = null
    canInstall.value = false
  })
}

export function useInstallPrompt() {
  const isStandalone = ref(false)

  function detect() {
    isStandalone.value =
      window.matchMedia?.('(display-mode: standalone)').matches || navigator.standalone === true
  }

  async function install() {
    if (!deferredPrompt) return false
    deferredPrompt.prompt()
    const choice = await deferredPrompt.userChoice
    deferredPrompt = null
    canInstall.value = false
    return choice?.outcome === 'accepted'
  }

  onMounted(detect)
  onUnmounted(() => {})

  return { canInstall, isStandalone, install }
}
