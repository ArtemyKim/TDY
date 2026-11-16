// 챗봇(TDY 교통 도우미) API — 기능 안내 (API.md §12-1)
import http from './http'

export const getAssistantFaq = () => http.get('/assistant/faq').then((r) => r.data)
