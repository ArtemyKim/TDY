// SSE 구독 컴포저블 — EventSource 로 실시간 수신, 실패 시 30초 폴링으로 자동 대체 (NFR-01, NFR-02)
import { ref, onUnmounted, getCurrentInstance } from 'vue'

/**
 * @param {object} opts
 *  url: SSE 주소, eventName: 수신할 이벤트명(예: 'buses'),
 *  onData(json): 데이터 콜백, poll(): 폴링 함수(Promise), pollMs: 폴링 주기(기본 30000)
 */
export function useSse({ url, eventName = 'message', onData, poll, pollMs = 30000 }) {
  const connected = ref(false)
  const usingPolling = ref(false)
  let es = null
  let timer = null
  let stopped = false

  function startPolling() {
    if (timer || stopped || !poll) return
    usingPolling.value = true
    poll()
    timer = setInterval(() => poll(), pollMs)
  }

  function stopPolling() {
    if (timer) clearInterval(timer)
    timer = null
    usingPolling.value = false
  }

  function start() {
    stopped = false
    if (typeof EventSource === 'undefined' || !url) {
      startPolling()
      return
    }
    try {
      es = new EventSource(url)
      es.addEventListener(eventName, (ev) => {
        connected.value = true
        try {
          onData && onData(JSON.parse(ev.data))
        } catch (e) { /* 잘못된 JSON 무시 */ }
      })
      es.onopen = () => {
        connected.value = true
        stopPolling()
      }
      es.onerror = () => {
        // 서버가 SSE 를 못 주면 EventSource 를 닫고 폴링으로 전환
        connected.value = false
        if (es) {
          es.close()
          es = null
        }
        startPolling()
      }
      // 연결이 늦으면 첫 값은 폴링으로 한 번 받아둔다
      if (poll) poll()
    } catch (e) {
      startPolling()
    }
  }

  function stop() {
    stopped = true
    if (es) es.close()
    es = null
    connected.value = false
    stopPolling()
  }

  // setup 밖(예: watch 안)에서 만들어도 경고가 나지 않도록 컴포넌트 안에서만 자동 정리
  if (getCurrentInstance()) onUnmounted(stop)

  return { start, stop, connected, usingPolling }
}
