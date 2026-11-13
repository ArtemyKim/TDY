// 즐겨찾기 스토어 — 정류장·노선·장소 3그룹, 토글 추가/삭제, 실행취소(같은 body 재POST), 순서 저장 (FR-09)
import { defineStore } from 'pinia'
import * as favApi from '@/api/favorite'

export const useFavoriteStore = defineStore('favorite', {
  state: () => ({
    stops: [], // FavStop[] { id, stop, arrivals }
    routes: [], // FavRoute[] { id, route }
    places: [], // FavPlace[] { id, name, address, lat, lng }
    loaded: false,
    loading: false,
  }),
  getters: {
    isFavStop: (s) => (stopId) => s.stops.some((f) => String(f.stop?.stopId) === String(stopId)),
    isFavRoute: (s) => (routeId) => s.routes.some((f) => String(f.route?.routeId) === String(routeId)),
    /** 장소는 id 가 없어 좌표(소수 4자리)로 비교 */
    isFavPlace: (s) => (lat, lng) =>
      s.places.some((f) => Number(f.lat).toFixed(4) === Number(lat).toFixed(4) && Number(f.lng).toFixed(4) === Number(lng).toFixed(4)),
  },
  actions: {
    async load() {
      this.loading = true
      try {
        const data = await favApi.listFavorites()
        this.stops = data.stops || []
        this.routes = data.routes || []
        this.places = data.places || []
        this.loaded = true
      } finally {
        this.loading = false
      }
    },
    /** body = { targetType:'STOP'|'ROUTE'|'PLACE', targetId?, name?, address?, lat?, lng? } */
    async add(body) {
      await favApi.addFavorite(body)
      await this.load()
    },
    async removeById(id) {
      await favApi.deleteFavorite(id)
      this.stops = this.stops.filter((f) => f.id !== id)
      this.routes = this.routes.filter((f) => f.id !== id)
      this.places = this.places.filter((f) => f.id !== id)
    },
    /** 정류장 즐겨찾기 토글 → true 면 추가됨 */
    async toggleStop(stop) {
      const found = this.stops.find((f) => String(f.stop?.stopId) === String(stop.stopId))
      if (found) {
        await this.removeById(found.id)
        return false
      }
      await this.add({ targetType: 'STOP', targetId: stop.stopId, name: stop.name })
      return true
    },
    async toggleRoute(route) {
      const found = this.routes.find((f) => String(f.route?.routeId) === String(route.routeId))
      if (found) {
        await this.removeById(found.id)
        return false
      }
      await this.add({ targetType: 'ROUTE', targetId: route.routeId, name: route.number })
      return true
    },
    async togglePlace(place) {
      const found = this.places.find(
        (f) => Number(f.lat).toFixed(4) === Number(place.lat).toFixed(4) && Number(f.lng).toFixed(4) === Number(place.lng).toFixed(4),
      )
      if (found) {
        await this.removeById(found.id)
        return false
      }
      await this.add({ targetType: 'PLACE', name: place.name, address: place.address, lat: place.lat, lng: place.lng })
      return true
    },
    /** 편집 모드에서 같은 그룹 안 위/아래 이동 (로컬만, 완료 시 saveOrder) */
    move(kind, i, d) {
      const list = this[kind]
      const j = i + d
      if (j < 0 || j >= list.length) return
      ;[list[i], list[j]] = [list[j], list[i]]
    },
    async saveOrder() {
      const ids = [...this.stops, ...this.routes, ...this.places].map((f) => f.id)
      await favApi.reorderFavorites(ids)
    },
    clear() {
      this.stops = []
      this.routes = []
      this.places = []
      this.loaded = false
    },
  },
})
