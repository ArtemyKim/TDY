// 좌석 예측 API — 차량별 예측, 시간대 평균, 모델 안내 (API.md §5, FR-05)
import http from './http'

export const getPrediction = (routeId, vehicleId, targetStopId) => http.get('/predictions', { params: { routeId, vehicleId, targetStopId } }).then((r) => r.data)
export const getHourly = (routeId, stopId) => http.get('/predictions/hourly', { params: { routeId, stopId } }).then((r) => r.data)
export const getAbout = () => http.get('/predictions/about').then((r) => r.data)
