<!-- PC 웹 왼쪽 패널 — 검색 (네이버 지도 PC 처럼). 패널 맨 위 검색창에 바로 입력하면 아래에 결과가 뜬다 (지도 위 검색바 없음).
     결과 선택: 정류장·역·노선 → 패널에서 상세, 장소 → 패널 위쪽 장소 카드(출발지로/도착지로) + 지도 이동.
     입력 전: 바로가기, 최근 검색 (이례상황은 지도에서만) (FR-02, FR-10, FR-11) -->
<script setup>
import { ref, computed, watch, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import SearchRow from '@/components/common/SearchRow.vue'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { useGeolocation } from '@/composables/useGeolocation'
import { search as searchApi } from '@/api/search'
import { routeClass } from '@/utils/format'

const router = useRouter()
const search = useSearchStore()
const map = useMapStore()
const geo = useGeolocation()
const { toast } = useToast()

const q = ref('')
const inputEl = ref(null)
const results = ref(null)
const searching = ref(false)
const place = ref(null) // 고른 장소 { name, address, lat, lng }

let timer = null
watch(q, (v) => {
  clearTimeout(timer)
  place.value = null
  if (!v.trim()) { results.value = null; return }
  timer = setTimeout(async () => {
    searching.value = true
    try {
      results.value = await searchApi(v.trim(), map.center.lat, map.center.lng)
    } catch (e) {
      results.value = { routes: [], stops: [], stations: [], places: [] }
    } finally {
      searching.value = false
    }
  }, 250)
})

/** 결과를 종류별 묶음으로 */
const groups = computed(() => {
  const r = results.value
  if (!r) return []
  const g = []
  const routes = (r.routes || []).map((x) => ({ kind: 'ROUTE', badge: x.number, badgeClass: routeClass(x), name: `${x.number}번 · ${x.type}`, sub: `${x.origin} → ${x.destination}`, data: x }))
  const stops = (r.stops || []).map((x) => ({ kind: 'STOP', badge: '정류장', name: `${x.name} 정류장`, sub: `${x.stopNumber || ''}${x.direction ? ' · ' + x.direction : ''}`, data: x }))
  const stations = (r.stations || []).map((x) => ({ kind: 'STATION', badge: '지하철', name: x.name, sub: x.line, data: x }))
  const places = (r.places || []).map((x) => ({ kind: 'PLACE', badge: '장소', name: x.name, sub: x.address, data: x }))
  if (places.length) g.push({ title: '장소', rows: places })
  if (stops.length) g.push({ title: '버스 정류장', rows: stops })
  if (routes.length) g.push({ title: '버스 노선', rows: routes })
  if (stations.length) g.push({ title: '지하철역', rows: stations })
  return g
})
/** 결과 종류 탭 — '' = 전체. 고른 종류가 새 결과에 없으면 전체로 보여 준다 */
const tab = ref('')
const shownGroups = computed(() => {
  const g = groups.value.filter((x) => x.title === tab.value)
  return g.length ? g : groups.value
})
const recentRows = computed(() =>
  search.recent.map((r) => ({ kind: r.targetType, badge: r.targetType === 'ROUTE' ? r.name.split('번')[0] : { STOP: '정류장', STATION: '지하철', PLACE: '장소' }[r.targetType] || '검색', badgeClass: r.targetType === 'ROUTE' ? 'blue' : '', name: r.name, sub: r.sub || '', data: r, recent: true })),
)

/** 정류장 행의 익명 게시판 아이콘 — 이 아이콘을 눌렀을 때만 메신저로 간다 (행 자체는 기존대로 정류장 상세) */
function openChat(row) {
  const d = row.data || {}
  const id = d.stopId ?? d.targetId
  if (id) router.push(`/chat/${id}`)
}

function open(row) {
  const d = row.data
  if (row.recent) {
    if (row.kind === 'ROUTE') return router.push(`/routes/${d.targetId}`)
    if (row.kind === 'STOP') { if (d.lat != null) map.setFocus({ lat: d.lat, lng: d.lng, stopId: d.targetId }); return router.push(`/stops/${d.targetId}`) }
    if (row.kind === 'STATION') return router.push(`/stations/${d.targetId}`)
    return showPlace({ name: d.name, address: d.sub, lat: d.lat, lng: d.lng })
  }
  if (row.kind === 'ROUTE') {
    search.addRecent({ targetType: 'ROUTE', targetId: d.routeId, name: `${d.number}번 · ${d.type}`, sub: `${d.origin} → ${d.destination}` })
    return router.push(`/routes/${d.routeId}`)
  }
  if (row.kind === 'STOP') {
    search.addRecent({ targetType: 'STOP', targetId: d.stopId, name: `${d.name} 정류장`, sub: row.sub, lat: d.lat, lng: d.lng })
    map.setFocus({ lat: d.lat, lng: d.lng, stopId: d.stopId })
    return router.push(`/stops/${d.stopId}`)
  }
  if (row.kind === 'STATION') {
    search.addRecent({ targetType: 'STATION', targetId: d.stationId, name: d.name, sub: row.sub, lat: d.lat, lng: d.lng })
    return router.push(`/stations/${d.stationId}`)
  }
  search.addRecent({ targetType: 'PLACE', name: d.name, sub: d.address, lat: d.lat, lng: d.lng })
  showPlace({ name: d.name, address: d.address, lat: d.lat, lng: d.lng })
}
function showPlace(p) {
  place.value = p
  if (p.lat != null && p.lng != null) map.setFocus({ lat: Number(p.lat), lng: Number(p.lng) })
}
function asOrigin() {
  search.setOrigin({ name: place.value.name, lat: Number(place.value.lat), lng: Number(place.value.lng), type: 'PLACE' })
  router.push('/directions')
}
async function asDest() {
  search.setDest({ name: place.value.name, lat: Number(place.value.lat), lng: Number(place.value.lng), type: 'PLACE' })
  if (search.origin.type === 'ME') {
    const p = await geo.locate()
    if (p.fallback) { toast('현재 위치를 가져오지 못했어요. 출발지를 골라 주세요'); return router.push('/directions') }
    search.setOrigin({ ...MY_LOCATION, lat: p.lat, lng: p.lng })
  }
  try {
    await search.findRoutes()
    router.push('/transit')
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
    router.push('/directions')
  }
}
function clear() { q.value = ''; place.value = null; nextTick(() => inputEl.value?.focus()) }

onMounted(() => {
  search.loadRecent()
  nextTick(() => inputEl.value?.focus())
})
</script>

<template>
  <div class="wp">
    <!-- 검색창 -->
    <div class="top">
      <div class="box">
        <Icon name="search" color="#4472B8" />
        <!-- v-model 은 한글 조합이 끝나야 값이 바뀌어 마지막 글자가 검색에서 빠진다 → input 이벤트로 바로 받는다 -->
        <input ref="inputEl" :value="q" type="search" @input="q = $event.target.value" placeholder="장소, 버스 정류장, 노선 번호 검색" autocomplete="off" @keydown.enter="shownGroups[0] && open(shownGroups[0].rows[0])" />
        <button v-if="q" type="button" class="x" aria-label="검색어 지우기" @click="clear"><Icon name="x" /></button>
      </div>
      <button type="button" class="dirbtn" title="길찾기" @click="router.push('/directions')"><Icon name="route" color="#fff" /><span>길찾기</span></button>
    </div>

    <div class="body">
      <!-- 고른 장소 카드 -->
      <div v-if="place" class="placecard">
        <b>{{ place.name }}</b>
        <span class="sub">{{ place.address }}</span>
        <div class="row" style="gap:8px;margin-top:6px">
          <button type="button" class="pbtn o" @click="asOrigin"><span class="dot8" style="background:#4472B8"></span>출발지로</button>
          <button type="button" class="pbtn p" @click="asDest"><span class="dot8" style="background:#FFBE87"></span>도착지로 · 경로 찾기</button>
        </div>
      </div>

      <!-- 검색 결과 -->
      <template v-if="q.trim()">
        <div v-if="searching && !groups.length" class="empty">검색 중…</div>
        <div v-else-if="!groups.length" class="empty">'{{ q.trim() }}' 검색 결과가 없어요</div>
        <!-- 종류별로 따로 보기: 장소가 많아도 버스·정류장을 스크롤 없이 찾게 -->
        <div v-if="groups.length > 1" class="tabs" role="tablist" aria-label="검색 결과 종류">
          <button type="button" class="tab" role="tab" :aria-selected="shownGroups.length > 1" @click="tab = ''">전체</button>
          <button v-for="g in groups" :key="g.title" type="button" class="tab" role="tab" :aria-selected="shownGroups.length === 1 && shownGroups[0].title === g.title" @click="tab = g.title">{{ g.title }} <small>{{ g.rows.length }}</small></button>
        </div>
        <section v-for="g in shownGroups" :key="g.title" class="sec">
          <h3>{{ g.title }} <small>{{ g.rows.length }}</small></h3>
          <SearchRow v-for="(r, i) in g.rows" :key="i" :badge="r.badge" :badge-class="r.badgeClass || ''" :name="r.name" :sub="r.sub" :chat="r.kind === 'STOP'" @click="open(r)" @chat="openChat(r)" />
        </section>
      </template>

      <!-- 입력 전 -->
      <template v-else>
        <div class="quick">
          <button type="button" @click="router.push('/routines')"><Icon name="clock" /><span>내 루틴</span></button>
          <button type="button" @click="router.push('/schedules')"><Icon name="cal" /><span>스케줄러</span></button>
          <button type="button" @click="router.push('/favorites')"><Icon name="star" /><span>즐겨찾기</span></button>
        </div>


        <section class="sec">
          <h3 class="row" style="justify-content:space-between">최근 검색<button v-if="recentRows.length" type="button" class="clr" @click="search.clearRecent()">전체 삭제</button></h3>
          <div v-if="!recentRows.length" class="empty sm">최근 검색 기록이 없어요</div>
          <SearchRow v-for="(r, i) in recentRows" :key="i" :badge="r.badge" :badge-class="r.badgeClass" :name="r.name" :sub="r.sub" :chat="r.kind === 'STOP'" deletable @click="open(r)" @chat="openChat(r)" @delete="search.removeRecent(r.data)" />
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
.wp { position: absolute; inset: 0; display: flex; flex-direction: column; background: #fff; }
.top { display: flex; align-items: center; gap: 8px; padding: 16px 16px 14px; border-bottom: 1px solid var(--line2); }
.box { flex: 1; display: flex; align-items: center; gap: 10px; height: 48px; padding: 0 12px 0 14px; border-radius: 10px; border: 2px solid var(--primary); background: #fff; }
.box input { flex: 1; min-width: 0; border: 0; outline: none; font-size: 15px; background: transparent; }
.box input::-webkit-search-cancel-button { display: none; }
.x { display: flex; align-items: center; justify-content: center; width: 28px; height: 28px; border-radius: 50%; }
.x:hover { background: var(--surf); }
.dirbtn { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 1px; width: 56px; height: 48px; border-radius: 10px; background: var(--primary); color: #fff; font-size: 11px; font-weight: 700; }
.dirbtn :deep(svg) { width: 18px; height: 18px; }
.body { flex: 1; min-height: 0; overflow-y: auto; padding: 0 16px 24px; }
.tabs { position: sticky; top: 0; z-index: 1; display: flex; flex-wrap: wrap; gap: 6px; padding: 12px 0 8px; background: #fff; }
.tab { height: 32px; padding: 0 12px; border-radius: 999px; border: 1.5px solid var(--line); font-size: 13px; font-weight: 700; color: var(--body); }
.tab small { font-weight: 700; color: var(--primary); }
.tab[aria-selected="true"] { background: var(--primary); border-color: var(--primary); color: #fff; }
.tab[aria-selected="true"] small { color: #fff; }
.sec { padding-top: 18px; }
.sec h3 { font-size: 13px; font-weight: 800; color: var(--navy); margin: 0 0 4px; }
.sec h3 small { color: var(--primary); font-weight: 700; margin-left: 4px; }
.clr { font-size: 12px; color: var(--sub); font-weight: 500; }
.empty { padding: 32px 0; text-align: center; font-size: 13px; color: var(--sub); }
.empty.sm { padding: 10px 0; text-align: left; }
.quick { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; padding-top: 16px; }
.quick button { display: flex; align-items: center; justify-content: center; gap: 6px; height: 40px; border-radius: 10px; background: var(--surf); font-size: 13px; font-weight: 700; color: var(--navy); }
.quick button:hover { background: var(--surf2); }
.quick :deep(svg) { width: 18px; height: 18px; }
.placecard { margin-top: 14px; padding: 14px; border-radius: 12px; border: 1px solid var(--line2); display: flex; flex-direction: column; gap: 2px; }
.placecard b { font-size: 16px; font-weight: 800; }
.placecard .sub { font-size: 12px; color: var(--sub); }
.pbtn { flex: 1; display: flex; align-items: center; justify-content: center; gap: 6px; height: 38px; border-radius: 8px; font-size: 13px; font-weight: 700; }
.pbtn.o { border: 1.5px solid var(--primary); color: var(--primary); background: #fff; }
.pbtn.p { background: var(--primary); color: #fff; }
:deep(.srow) { height: 52px !important; }
:deep(.srow:hover) { background: #FAFBFD; }
</style>
