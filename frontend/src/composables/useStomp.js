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
   * @param {(msg:object)=>void} onMine 내가 보낸 글의 mine=true 사본 (/user/queue/chat) — 작성자에게만 온다
   * @param {()=>void} onReconnect 끊겼다 다시 붙었을 때 (첫 연결에는 부르지 않는다). 끊긴 동안 놓친 글을 다시 받아오라는 신호
   * @param {(like:object)=>void} onLike 누군가 👍 을 눌러 수가 바뀌었을 때 (/topic/chat/likes) — { id, likeCount }
   * @param {(del:object)=>void} onDeleted 글쓴이가 자기 글을 지웠을 때 (/topic/chat/deleted) — { id }
   */
  function connect(destination, onMessage, token, onError, onMine, onReconnect, onLike, onDeleted) {
    disconnect()
    let connects = 0
    try {
      client = new Client({
        brokerURL: brokerUrl(),
        reconnectDelay: 5000,
        connectHeaders: token ? { Authorization: `Bearer ${token}` } : {},
        onConnect: () => {
          connected.value = true
          error.value = ''
          connects += 1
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
          // 👍 수 변화 — 모두에게 브로드캐스트된다 (누가 눌렀는지는 오지 않는다)
          if (onLike) {
            client.subscribe('/topic/chat/likes', (frame) => {
              try {
                onLike(JSON.parse(frame.body))
              } catch (e) { /* ignore */ }
            })
          }
          // 글쓴이가 지운 글 — 모두의 화면에서 같이 사라지게
          if (onDeleted) {
            client.subscribe('/topic/chat/deleted', (frame) => {
              try {
                onDeleted(JSON.parse(frame.body))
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
          // 끊겼다 다시 붙은 경우: 그사이 올라온 글은 받지 못했으므로 다시 받아오라고 알린다
          if (connects > 1) onReconnect && onReconnect()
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
