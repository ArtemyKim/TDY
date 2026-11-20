// 좁은 화면(폰 브라우저·안드로이드 앱) 여부 — styles/desktop.css 의 폰 기준(가로 960px 미만)과 같은 값 (NFR-04).
// CSS 만으로 안 되는 동작 차이(홈 = 지도, 정류장 핀 탭 = 아래 시트)에만 쓴다. 창 크기가 바뀌면 따라 바뀐다.
import { ref } from 'vue'

const mq = typeof window !== 'undefined' && window.matchMedia ? window.matchMedia('(max-width: 959px)') : null
const phone = ref(!!mq?.matches)
mq?.addEventListener('change', (e) => { phone.value = e.matches })

export function useIsPhone() {
  return phone
}
