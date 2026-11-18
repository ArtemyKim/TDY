// 챗봇(TDY 교통 도우미) API — 기능 안내, 버스·정류장 조회 (API.md §12-1)
import http from './http'

export const getAssistantFaq = () => http.get('/assistant/faq').then((r) => r.data)
/** 정류장 이름 검색 — DB 전용 (/search 는 TMAP POI 를 써서 챗봇에서는 쓰지 않는다) */
export const searchStops = (q) => http.get('/stops', { params: { q } }).then((r) => r.data)
/** 노선 하나·정류장 하나의 도착 카드 — 이 노선만 실시간 등록 */
export const getAssistantArrival = (routeId, stopId) => http.get('/assistant/arrival', { params: { routeId, stopId } }).then((r) => r.data)
/** 문장 → 기능·이름 { type, route, from, to, place } (4단계 AI, 로컬 Ollama). AI 가 꺼져 있으면 204 → null.
 *  첫 질문은 모델 불러오기로 10초쯤 걸려 이 요청만 제한 시간을 25초로 (기본 15초) */
export const getAssistantIntent = (text) => http.get('/assistant/understand', { params: { text }, timeout: 25000 }).then((r) => r.data || null)
