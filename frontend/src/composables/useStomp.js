// STOMP(WebSocket) 컴포저블 — 익명 메신저 구독(/topic/chat/stop/{stopId}, /topic/chat/all)·전송(/app/chat)·오류(/user/queue/errors) (API.md §12)
import { ref, onUnmounted } from 'vue'
import { Client } from '@stomp/stompjs'
import { brokerUrl } from '@/api/chat'

export function useStomp() {
  const connected = ref(false)
  const error = ref('')
  let client = null
  let subscription = null

  /**
   * 연결 후 채널 구독.
   * @param {string} destination 예: /topic/chat/stop/123 또는 /topic/chat/all
   * @param {(msg:object)=>void} onMessage 수신 메시지(JSON)
   * @param {string} token JWT (있으면 CONNECT 헤더에 포함)
   * @param {(err:object)=>void} onError 서버 오류 (/user/queue/errors)
   * @param {(msg:object)=>void} onMine 내가 보낸 글의 mine=true 사본 (/user/queue/chat)
   */
  function connect(destination, onMessage, token, onError, onMine) {
    disconnect()
    try {
      client = new Client({
        brokerURL: brokerUrl(),
        reconnectDelay: 5000,
        connectHeaders: token ? { Authorization: `Bearer ${token}` } : {},
        onConnect: () => {
          connected.value = true
          error.value = ''
          subscription = client.subscribe(destination, (frame) => {
            try {
              onMessage(JSON.parse(frame.body))
            } catch (e) { /* ignore */ }
          })
          // 내가 보낸 글의 사본 (mine=true) — 서버가 작성자에게만 보낸다
          if (onMine) {
            client.subscribe('/user/queue/chat', (frame) => {
              try {
                onMine(JSON.parse(frame.body))
              } catch (e) { /* ignore */ }
            })
          }
          // 서버가 오류를 /user/queue/errors 로 보내는 경우 (CHAT_TOO_FAR 등)
          client.subscribe('/user/queue/errors', (frame) => {
            try {
              const err = JSON.parse(frame.body)
              error.value = err.code || err.message || '오류'
              onError && onError(err)
            } catch (e) {
              error.value = frame.body
              onError && onError({ code: 'ERROR', message: frame.body })
            }
          })
        },
        onStompError: (frame) => {
          // STOMP ERROR 프레임: message 헤더에 code 가 담겨 올 수 있다
          error.value = frame.headers?.message || 'STOMP 오류'
          connected.value = false
        },
        onWebSocketClose: () => {
          connected.value = false
        },
        onWebSocketError: () => {
          connected.value = false
          error.value = 'WS_ERROR'
        },
      })
      client.activate()
    } catch (e) {
      error.value = 'WS_ERROR'
    }
  }

  /** /app/chat 으로 메시지 전송 🔒. body: { stopId, content, lat, lng } */
  function send(body) {
    if (!client || !connected.value) {
      error.value = 'NOT_CONNECTED'
      return false
    }
    try {
      client.publish({ destination: '/app/chat', body: JSON.stringify(body) })
      return true
    } catch (e) {
      error.value = 'SEND_FAILED'
      return false
    }
  }

  function disconnect() {
    try {
      subscription && subscription.unsubscribe()
      client && client.deactivate()
    } catch (e) { /* ignore */ }
    subscription = null
    client = null
    connected.value = false
  }

  onUnmounted(disconnect)

  return { connected, error, connect, send, disconnect }
}
